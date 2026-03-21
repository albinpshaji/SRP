package com.project.Sevana.service.ai;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.Sevana.DTO.ai.AiRequirementMatchPreviewRequestDTO;

@Service
public class GeminiAiClient implements AiClient {

    private static final Logger log = LoggerFactory.getLogger(GeminiAiClient.class);
    private static final Pattern RETRY_DELAY_PATTERN = Pattern.compile("\"retryDelay\"\\s*:\\s*\"(\\d+)s\"");

    private final ObjectMapper objectMapper;
    private final RestClient restClient;
    private final boolean aiEnabled;
    private final String provider;
    private final String apiKey;
    private final String model;
    private volatile Instant blockedUntil = Instant.EPOCH;

    public GeminiAiClient(
            @Value("${ai.matching.enabled:${ai.enabled:false}}") boolean aiEnabled,
            @Value("${ai.matching.provider:${ai.provider:gemini}}") String provider,
            @Value("${ai.matching.api-key:${ai.api-key:}}") String configuredApiKey,
            @Value("${AI_MATCHING_API_KEY:${AI_API_KEY:}}") String environmentApiKey,
            @Value("${ai.matching.model:${ai.model:gemini-2.5-flash}}") String model,
            @Value("${ai.matching.timeout-ms:${ai.timeout-ms:20000}}") long timeoutMs,
            @Value("${ai.gemini.base-url:https://generativelanguage.googleapis.com}") String baseUrl) {
        this.objectMapper = JsonMapper.builder().build();
        this.aiEnabled = aiEnabled;
        this.provider = provider == null ? "gemini" : provider.trim();
        this.apiKey = resolveApiKey(configuredApiKey, environmentApiKey);
        this.model = model;

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(timeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(timeoutMs));
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public boolean isEnabled() {
        return aiEnabled
                && "gemini".equalsIgnoreCase(provider)
                && !apiKey.isBlank();
    }

    @Override
    public List<AiRequirementRankResult> rankRequirementMatches(
            AiRequirementMatchPreviewRequestDTO request,
            List<AiRequirementCandidate> candidates) {
        if (!isEnabled()) {
            throw new IllegalStateException("AI provider is disabled");
        }
        if (Instant.now().isBefore(blockedUntil)) {
            throw new AiRateLimitException("Gemini is temporarily rate-limited.", blockedUntil);
        }

        try {
            Map<String, Object> payload = buildPayload(request, candidates);
            String responseText = restClient.post()
                    .uri("/v1beta/models/{model}:generateContent?key={key}", model, apiKey)
                    .body(payload)
                    .retrieve()
                    .body(String.class);

            JsonNode responseNode = objectMapper.readTree(responseText);
            String jsonText = extractResponseText(responseNode);
            JsonNode rankingNode;
            try {
                rankingNode = objectMapper.readTree(stripMarkdownCodeFence(jsonText));
            } catch (Exception parseException) {
                throw new IllegalStateException("Gemini returned invalid ranking JSON. finishReason="
                        + extractFinishReason(responseNode), parseException);
            }
            JsonNode matchesNode = rankingNode.get("matches");
            if (matchesNode == null || !matchesNode.isArray()) {
                throw new IllegalStateException("Gemini response did not contain a matches array");
            }

            List<AiRequirementRankResult> results = new ArrayList<>();
            for (JsonNode matchNode : matchesNode) {
                results.add(parseRankResult(matchNode));
            }
            return results;
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 429) {
                blockedUntil = Instant.now().plus(parseRetryDelay(exception.getResponseBodyAsString()));
                throw new AiRateLimitException("Gemini rate limit exceeded.", blockedUntil);
            }
            log.warn("Gemini ranking HTTP failure. status={}, body={}",
                    exception.getStatusCode(),
                    exception.getResponseBodyAsString());
            throw new IllegalStateException("Gemini ranking failed", exception);
        } catch (Exception exception) {
            log.warn("Gemini ranking failed: {}", exception.getMessage(), exception);
            throw new IllegalStateException("Gemini ranking failed", exception);
        }
    }

    private Map<String, Object> buildPayload(
            AiRequirementMatchPreviewRequestDTO request,
            List<AiRequirementCandidate> candidates) {
        List<Map<String, Object>> promptCandidates = candidates.stream()
                .map(candidate -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("requirementId", candidate.requirementId());
                    item.put("ngoUsername", candidate.ngoUsername());
                    item.put("ngoLocation", candidate.ngoLocation());
                    item.put("title", candidate.requirementTitle());
                    item.put("category", candidate.category());
                    item.put("urgency", candidate.urgency());
                    item.put("descriptionSnippet", candidate.requirementDescriptionSnippet());
                    item.put("distanceKm", candidate.distanceKm());
                    item.put("deterministicHints", candidate.promptReasons().stream().limit(2).toList());
                    return item;
                })
                .toList();

        Map<String, Object> donorDraft = new LinkedHashMap<>();
        donorDraft.put("title", safeText(request.getTitle(), 140));
        donorDraft.put("category", safeText(request.getCategory(), 80));
        donorDraft.put("description", safeText(request.getDescription(), 160));
        donorDraft.put("pickupLatitude", request.getPickupLatitude());
        donorDraft.put("pickupLongitude", request.getPickupLongitude());
        donorDraft.put("ngoId", request.getNgoId());

        String prompt;
        try {
            prompt = """
                    You are ranking NGO requirement matches for a donation draft.
                    Use only the provided candidate list. Never invent or reference any other requirement IDs.
                    Prefer exact need fit. If fit is similar, prioritize higher urgency.
                    Return strict JSON only in this exact shape:
                    {
                      "matches": [
                        {
                          "requirementId": 123,
                          "score": 0,
                          "confidence": "HIGH",
                          "reasons": ["short reason"],
                          "fitSummary": "short summary",
                          "missingInfo": ["optional missing detail"]
                        }
                      ]
                    }
                    Rules:
                    - score must be an integer from 0 to 100
                    - confidence must be one of HIGH, MEDIUM, LOW
                    - return at most 3 matches
                    - each match may include at most 2 reasons
                    - each reason must be short, specific, and under 12 words
                    - fitSummary must be under 18 words
                    - missingInfo may include at most 2 short items
                    - missingInfo should mention only donor details that would improve confidence
                    - keep the JSON compact and do not add any explanation outside the JSON

                    Donor draft:
                    %s

                    Candidate requirements:
                    %s
                    """.formatted(
                    objectMapper.writeValueAsString(donorDraft),
                    objectMapper.writeValueAsString(promptCandidates));
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to build Gemini prompt", exception);
        }

        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("temperature", 0.2);
        generationConfig.put("maxOutputTokens", 384);
        generationConfig.put("responseMimeType", "application/json");

        Map<String, Object> textPart = Map.of("text", prompt);
        Map<String, Object> content = Map.of("parts", List.of(textPart));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("contents", List.of(content));
        payload.put("generationConfig", generationConfig);
        return payload;
    }

    private String extractResponseText(JsonNode responseNode) {
        if (responseNode == null) {
            throw new IllegalStateException("Gemini response body was empty");
        }

        JsonNode candidatesNode = responseNode.path("candidates");
        if (!candidatesNode.isArray() || candidatesNode.isEmpty()) {
            throw new IllegalStateException("Gemini response did not include candidates");
        }

        JsonNode partsNode = candidatesNode.get(0)
                .path("content")
                .path("parts");

        if (!partsNode.isArray() || partsNode.isEmpty()) {
            throw new IllegalStateException("Gemini response did not contain text parts");
        }

        StringBuilder textBuilder = new StringBuilder();
        for (JsonNode partNode : partsNode) {
            String partText = trimToNull(partNode.path("text").asText(null));
            if (partText != null) {
                textBuilder.append(partText);
            }
        }

        String combinedText = textBuilder.toString().trim();
        if (combinedText.isEmpty()) {
            throw new IllegalStateException("Gemini response text was empty. finishReason="
                    + extractFinishReason(responseNode));
        }
        return combinedText;
    }

    private String extractFinishReason(JsonNode responseNode) {
        if (responseNode == null) {
            return "unknown";
        }

        JsonNode finishReasonNode = responseNode.path("candidates").path(0).path("finishReason");
        String finishReason = trimToNull(finishReasonNode.asText(null));
        return finishReason == null ? "unknown" : finishReason;
    }

    private Duration parseRetryDelay(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return Duration.ofSeconds(30);
        }

        Matcher matcher = RETRY_DELAY_PATTERN.matcher(responseBody);
        if (!matcher.find()) {
            return Duration.ofSeconds(30);
        }

        try {
            return Duration.ofSeconds(Long.parseLong(matcher.group(1)));
        } catch (NumberFormatException exception) {
            return Duration.ofSeconds(30);
        }
    }

    private AiRequirementRankResult parseRankResult(JsonNode matchNode) {
        Long requirementId = matchNode.path("requirementId").isNumber()
                ? matchNode.path("requirementId").asLong()
                : null;
        Integer score = matchNode.path("score").isNumber()
                ? matchNode.path("score").asInt()
                : null;
        String confidence = normalizeConfidence(matchNode.path("confidence").asText(null));
        String fitSummary = trimToNull(matchNode.path("fitSummary").asText(null));
        List<String> reasons = readStringArray(matchNode.path("reasons"));
        List<String> missingInfo = readStringArray(matchNode.path("missingInfo"));

        return new AiRequirementRankResult(requirementId, score, confidence, reasons, fitSummary, missingInfo);
    }

    private List<String> readStringArray(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }

        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            String value = trimToNull(item.asText(null));
            if (value != null) {
                values.add(value);
            }
        }
        return values;
    }

    private String normalizeConfidence(String value) {
        String normalized = trimToNull(value);
        if (normalized == null) {
            return null;
        }
        normalized = normalized.toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "HIGH", "MEDIUM", "LOW" -> normalized;
            default -> null;
        };
    }

    private String safeText(String value, int maxLength) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            return "";
        }
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }

    private String stripMarkdownCodeFence(String value) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.startsWith("```")) {
            trimmed = trimmed.replaceFirst("^```(?:json)?", "").replaceFirst("```$", "").trim();
        }
        return trimmed;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String resolveApiKey(String configuredApiKey, String environmentApiKey) {
        String directKey = trimToNull(configuredApiKey);
        if (directKey != null) {
            return directKey;
        }
        String envKey = trimToNull(environmentApiKey);
        return envKey == null ? "" : envKey;
    }
}
