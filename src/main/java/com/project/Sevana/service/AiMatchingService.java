package com.project.Sevana.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.project.Sevana.DTO.AiRequirementMatchDTO;
import com.project.Sevana.DTO.AiRequirementMatchPreviewRequestDTO;
import com.project.Sevana.DTO.AiRequirementMatchPreviewResponseDTO;
import com.project.Sevana.model.Requirements;
import com.project.Sevana.model.Users;
import com.project.Sevana.repo.Ngorequirementrepo;
import com.project.Sevana.service.ai.AiClient;
import com.project.Sevana.service.ai.AiRequirementCandidate;
import com.project.Sevana.service.ai.AiRequirementRankResult;
import com.project.Sevana.service.ai.AiRateLimitException;

@Service
public class AiMatchingService {

    private static final Logger log = LoggerFactory.getLogger(AiMatchingService.class);
    private static final int CANDIDATE_LIMIT = 8;
    private static final int RESPONSE_LIMIT = 5;

    private static final Set<String> STOP_WORDS = Set.of(
            "a", "an", "and", "are", "as", "at", "be", "by", "for", "from", "in", "is", "it",
            "of", "on", "or", "that", "the", "this", "to", "with", "your");

    private static final Map<String, String> CATEGORY_SYNONYMS = buildCategorySynonyms();

    private final Ngorequirementrepo ngorequirementrepo;
    private final AiClient aiClient;

    public AiMatchingService(Ngorequirementrepo ngorequirementrepo, AiClient aiClient) {
        this.ngorequirementrepo = ngorequirementrepo;
        this.aiClient = aiClient;
    }

    @Transactional(readOnly = true)
    public AiRequirementMatchPreviewResponseDTO previewRequirementMatches(AiRequirementMatchPreviewRequestDTO request) {
        validateRequest(request);

        List<AiRequirementCandidate> candidates = ngorequirementrepo.findActiveOpenRequirements(request.getNgoId()).stream()
                .map(requirement -> toCandidate(requirement, request))
                .sorted(Comparator.comparingDouble(AiRequirementCandidate::deterministicScore).reversed())
                .limit(CANDIDATE_LIMIT)
                .toList();

        AiRequirementMatchPreviewResponseDTO response = new AiRequirementMatchPreviewResponseDTO();
        if (candidates.isEmpty()) {
            response.setFallbackUsed(false);
            return response;
        }

        List<AiRequirementMatchDTO> deterministicMatches = candidates.stream()
                .limit(RESPONSE_LIMIT)
                .map(this::toFallbackMatch)
                .toList();

        if (!aiClient.isEnabled()) {
            response.setFallbackUsed(true);
            response.setMatches(deterministicMatches);
            return response;
        }

        try {
            List<AiRequirementRankResult> rankedMatches = aiClient.rankRequirementMatches(request, candidates);
            response.setMatches(mergeProviderRanking(candidates, deterministicMatches, rankedMatches));
            response.setFallbackUsed(false);
            return response;
        } catch (AiRateLimitException exception) {
            log.warn("Falling back to deterministic requirement ranking due to Gemini rate limiting. retryAfterSeconds={}",
                    exception.getRetryAfterSeconds());
            response.setFallbackUsed(true);
            response.setRateLimited(true);
            response.setRetryAfterSeconds(exception.getRetryAfterSeconds());
            response.setMatches(deterministicMatches);
            return response;
        } catch (Exception exception) {
            log.warn("Falling back to deterministic requirement ranking: {}", exception.getMessage());
            response.setFallbackUsed(true);
            response.setMatches(deterministicMatches);
            return response;
        }
    }

    private void validateRequest(AiRequirementMatchPreviewRequestDTO request) {
        String title = trimToNull(request.getTitle());
        String category = trimToNull(request.getCategory());
        String description = trimToNull(request.getDescription());

        if (title == null) {
            throw new IllegalArgumentException("Title is required for AI matching.");
        }
        if (category == null && description == null) {
            throw new IllegalArgumentException("Provide a category or description for AI matching.");
        }
    }

    private List<AiRequirementMatchDTO> mergeProviderRanking(
            List<AiRequirementCandidate> candidates,
            List<AiRequirementMatchDTO> deterministicMatches,
            List<AiRequirementRankResult> rankedMatches) {
        Map<Long, AiRequirementCandidate> candidateById = candidates.stream()
                .collect(Collectors.toMap(AiRequirementCandidate::requirementId, candidate -> candidate, (left, right) -> left, LinkedHashMap::new));

        List<AiRequirementMatchDTO> merged = new ArrayList<>();
        Set<Long> seenRequirementIds = new HashSet<>();

        for (AiRequirementRankResult rankedMatch : rankedMatches) {
            validateProviderResult(rankedMatch, candidateById);
            if (!seenRequirementIds.add(rankedMatch.requirementId())) {
                continue;
            }

            AiRequirementCandidate candidate = candidateById.get(rankedMatch.requirementId());
            merged.add(toProviderMatch(candidate, rankedMatch));
            if (merged.size() >= RESPONSE_LIMIT) {
                break;
            }
        }

        for (AiRequirementMatchDTO fallbackMatch : deterministicMatches) {
            if (merged.size() >= RESPONSE_LIMIT) {
                break;
            }
            if (seenRequirementIds.add(fallbackMatch.getRequirementId())) {
                merged.add(fallbackMatch);
            }
        }

        return merged;
    }

    private void validateProviderResult(
            AiRequirementRankResult rankedMatch,
            Map<Long, AiRequirementCandidate> candidateById) {
        if (rankedMatch.requirementId() == null || !candidateById.containsKey(rankedMatch.requirementId())) {
            throw new IllegalStateException("AI response referenced an unknown requirement");
        }
        if (rankedMatch.score() == null || rankedMatch.score() < 0 || rankedMatch.score() > 100) {
            throw new IllegalStateException("AI response returned an invalid score");
        }
        if (rankedMatch.confidence() == null) {
            throw new IllegalStateException("AI response returned an invalid confidence");
        }
        if (trimToNull(rankedMatch.fitSummary()) == null) {
            throw new IllegalStateException("AI response fit summary was blank");
        }
    }

    private AiRequirementMatchDTO toProviderMatch(AiRequirementCandidate candidate, AiRequirementRankResult rankedMatch) {
        AiRequirementMatchDTO dto = buildBaseMatch(candidate);
        dto.setScore(rankedMatch.score());
        dto.setConfidence(rankedMatch.confidence());
        dto.setReasons(limitStrings(rankedMatch.reasons(), 3));
        dto.setFitSummary(rankedMatch.fitSummary().trim());
        dto.setMissingInfo(limitStrings(rankedMatch.missingInfo(), 3));
        return dto;
    }

    private AiRequirementMatchDTO toFallbackMatch(AiRequirementCandidate candidate) {
        AiRequirementMatchDTO dto = buildBaseMatch(candidate);
        dto.setScore((int) Math.round(Math.min(100d, candidate.deterministicScore())));
        dto.setConfidence(confidenceForScore(candidate.deterministicScore()));
        dto.setReasons(limitStrings(candidate.deterministicReasons(), 3));
        dto.setFitSummary(candidate.fallbackSummary());
        dto.setMissingInfo(limitStrings(candidate.fallbackMissingInfo(), 3));
        return dto;
    }

    private AiRequirementMatchDTO buildBaseMatch(AiRequirementCandidate candidate) {
        AiRequirementMatchDTO dto = new AiRequirementMatchDTO();
        dto.setRequirementId(candidate.requirementId());
        dto.setNgoUserId(candidate.ngoUserId());
        dto.setNgoUsername(candidate.ngoUsername());
        dto.setNgoLocation(candidate.ngoLocation());
        dto.setRequirementTitle(candidate.requirementTitle());
        dto.setCategory(candidate.category());
        dto.setUrgency(candidate.urgency());
        dto.setQuantity(candidate.quantity());
        dto.setFulfilledQuantity(candidate.fulfilledQuantity());
        dto.setDistanceKm(candidate.distanceKm());
        return dto;
    }

    private AiRequirementCandidate toCandidate(Requirements requirement, AiRequirementMatchPreviewRequestDTO request) {
        Users ngo = requirement.getUser();
        String normalizedDraftCategory = normalizeCategory(request.getCategory());
        String normalizedRequirementCategory = normalizeCategory(requirement.getCategory());

        List<String> reasons = new ArrayList<>();
        double totalScore = 0d;

        if (normalizedDraftCategory != null && normalizedDraftCategory.equals(normalizedRequirementCategory)) {
            totalScore += 40;
            reasons.add("Category matches the need directly.");
        } else if (normalizedDraftCategory != null && normalizedRequirementCategory != null) {
            totalScore += 8;
            reasons.add("Category is related, but not an exact match.");
        }

        Set<String> draftTokens = tokenize(request.getTitle(), request.getDescription(), request.getCategory());
        Set<String> requirementTokens = tokenize(requirement.getTitle(), requirement.getDescription(), requirement.getCategory());
        double similarity = jaccardSimilarity(draftTokens, requirementTokens);
        double textScore = similarity * 30d;
        totalScore += textScore;
        if (similarity >= 0.35) {
            reasons.add("Description strongly overlaps with the requirement.");
        } else if (similarity >= 0.18) {
            reasons.add("Description has several matching keywords.");
        }

        int urgencyScore = switch (requirement.getUrgency()) {
            case SOS -> 15;
            case URGENT -> 10;
            case NORMAL -> 5;
        };
        totalScore += urgencyScore;
        if (urgencyScore >= 10) {
            reasons.add("Urgency is high for this requirement.");
        }

        Double distanceKm = calculateDistanceKm(
                request.getPickupLatitude(),
                request.getPickupLongitude(),
                ngo.getLatitude(),
                ngo.getLongitude());
        if (distanceKm != null) {
            double distanceScore = distanceScore(distanceKm);
            totalScore += distanceScore;
            if (distanceScore >= 7) {
                reasons.add("The NGO is relatively close to the handoff location.");
            }
        }

        if ("VERIFIED".equalsIgnoreCase(ngo.getIsverified())) {
            totalScore += 5;
            reasons.add("The NGO is verified.");
        }

        List<String> missingInfo = new ArrayList<>();
        if (trimToNull(request.getDescription()) == null) {
            missingInfo.add("A more detailed item description would improve the match.");
        }
        if (request.getPickupLatitude() == null || request.getPickupLongitude() == null) {
            missingInfo.add("Pickup location would improve distance-based ranking.");
        }

        String descriptionSnippet = clipText(requirement.getDescription(), 100);
        String summary = buildFallbackSummary(requirement, ngo, distanceKm, similarity);

        return new AiRequirementCandidate(
                requirement.getRequirementid(),
                ngo.getUserid(),
                ngo.getUsername(),
                ngo.getLocation(),
                requirement.getTitle(),
                requirement.getCategory(),
                requirement.getUrgency().name(),
                requirement.getQuantity(),
                requirement.getFulfilledQuantity(),
                distanceKm == null ? null : roundToOneDecimal(distanceKm),
                totalScore,
                reasons,
                summary,
                missingInfo,
                descriptionSnippet);
    }

    private String buildFallbackSummary(Requirements requirement, Users ngo, Double distanceKm, double similarity) {
        StringBuilder builder = new StringBuilder();
        builder.append(requirement.getUrgency().name()).append(" need from ").append(ngo.getUsername()).append(".");
        if (similarity >= 0.18) {
            builder.append(" The requirement text overlaps with this donation.");
        }
        if (distanceKm != null) {
            builder.append(" Approx. ").append(roundToOneDecimal(distanceKm)).append(" km away.");
        }
        return builder.toString();
    }

    private List<String> limitStrings(List<String> values, int maxItems) {
        if (values == null) {
            return List.of();
        }
        return values.stream()
                .map(this::trimToNull)
                .filter(value -> value != null)
                .distinct()
                .limit(maxItems)
                .toList();
    }

    private String confidenceForScore(double score) {
        if (score >= 75) {
            return "HIGH";
        }
        if (score >= 45) {
            return "MEDIUM";
        }
        return "LOW";
    }

    private String normalizeCategory(String value) {
        String normalized = trimToNull(value);
        if (normalized == null) {
            return null;
        }
        normalized = normalized.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return CATEGORY_SYNONYMS.getOrDefault(normalized, normalized);
    }

    private Set<String> tokenize(String... values) {
        Set<String> tokens = new HashSet<>();
        for (String value : values) {
            String normalized = normalizeText(value);
            if (normalized.isBlank()) {
                continue;
            }
            for (String token : normalized.split("\\s+")) {
                if (!token.isBlank() && !STOP_WORDS.contains(token)) {
                    tokens.add(CATEGORY_SYNONYMS.getOrDefault(token, token));
                }
            }
        }
        return tokens;
    }

    private double jaccardSimilarity(Set<String> first, Set<String> second) {
        if (first.isEmpty() || second.isEmpty()) {
            return 0d;
        }

        Set<String> intersection = new HashSet<>(first);
        intersection.retainAll(second);

        Set<String> union = new HashSet<>(first);
        union.addAll(second);
        return union.isEmpty() ? 0d : (double) intersection.size() / union.size();
    }

    private double distanceScore(double distanceKm) {
        if (distanceKm <= 5) {
            return 10;
        }
        if (distanceKm <= 15) {
            return 7;
        }
        if (distanceKm <= 40) {
            return 4;
        }
        return 1;
    }

    private Double calculateDistanceKm(Double startLat, Double startLon, Double endLat, Double endLon) {
        if (startLat == null || startLon == null || endLat == null || endLon == null) {
            return null;
        }

        double earthRadiusKm = 6371d;
        double latitudeDelta = Math.toRadians(endLat - startLat);
        double longitudeDelta = Math.toRadians(endLon - startLon);
        double a = Math.sin(latitudeDelta / 2) * Math.sin(latitudeDelta / 2)
                + Math.cos(Math.toRadians(startLat)) * Math.cos(Math.toRadians(endLat))
                * Math.sin(longitudeDelta / 2) * Math.sin(longitudeDelta / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return earthRadiusKm * c;
    }

    private String clipText(String value, int maxLength) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            return "";
        }
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }

    private String normalizeText(String value) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            return "";
        }
        return trimmed.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\s]", " ");
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private double roundToOneDecimal(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private static Map<String, String> buildCategorySynonyms() {
        Map<String, String> synonyms = new HashMap<>();
        synonyms.put("food", "food");
        synonyms.put("groceries", "food");
        synonyms.put("rice", "food");
        synonyms.put("clothes", "clothing");
        synonyms.put("clothing", "clothing");
        synonyms.put("garments", "clothing");
        synonyms.put("medicine", "medical");
        synonyms.put("medical", "medical");
        synonyms.put("medicines", "medical");
        synonyms.put("books", "education");
        synonyms.put("education", "education");
        synonyms.put("educational", "education");
        synonyms.put("electronics", "electronics");
        synonyms.put("devices", "electronics");
        synonyms.put("other", "other");
        return synonyms;
    }
}
