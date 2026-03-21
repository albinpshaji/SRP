package com.project.Sevana.service.chat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.project.Sevana.DTO.chat.WebsiteChatMessageDTO;
import com.project.Sevana.DTO.chat.WebsiteChatRequestDTO;
import com.project.Sevana.DTO.chat.WebsiteChatResponseDTO;

@Service
public class WebsiteChatService {

    private static final Logger log = LoggerFactory.getLogger(WebsiteChatService.class);

    private final ObjectMapper objectMapper = JsonMapper.builder().build();
    private final RestClient restClient;
    private final boolean aiEnabled;
    private final String provider;
    private final String apiKey;
    private final String model;

    public WebsiteChatService(
            @Value("${ai.chat.enabled:${ai.enabled:false}}") boolean aiEnabled,
            @Value("${ai.chat.provider:${ai.provider:gemini}}") String provider,
            @Value("${ai.chat.api-key:${ai.api-key:}}") String configuredApiKey,
            @Value("${AI_CHAT_API_KEY:${AI_API_KEY:}}") String environmentApiKey,
            @Value("${ai.chat.model:${ai.model:gemini-2.5-flash}}") String model,
            @Value("${ai.chat.timeout-ms:${ai.timeout-ms:20000}}") long timeoutMs,
            @Value("${ai.gemini.base-url:https://generativelanguage.googleapis.com}") String baseUrl) {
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

    public WebsiteChatResponseDTO chat(WebsiteChatRequestDTO request) {
        String message = trimToNull(request.getMessage());
        if (message == null) {
            throw new IllegalArgumentException("Message is required.");
        }

        WebsiteChatResponseDTO knownFallback = knownFallbackAnswer(message, request.getRole(), request.getCurrentPath());
        if (knownFallback != null) {
            knownFallback.setFallbackUsed(true);
            return knownFallback;
        }

        if (isAiEnabled()) {
            try {
                WebsiteChatResponseDTO response = chatWithGemini(request);
                response.setFallbackUsed(false);
                return response;
            } catch (RestClientResponseException exception) {
                log.warn("Website chatbot Gemini HTTP failure. status={}, body={}",
                        exception.getStatusCode(),
                        exception.getResponseBodyAsString());
            } catch (Exception exception) {
                log.warn("Website chatbot fell back to local answers: {}", exception.getMessage(), exception);
            }
        } else {
            log.info("Website chatbot Gemini integration is disabled. ai.enabled={}, provider={}, apiKeyPresent={}",
                    aiEnabled,
                    provider,
                    !apiKey.isBlank());
        }

        WebsiteChatResponseDTO fallback = genericFallbackAnswer(request.getRole(), request.getCurrentPath());
        fallback.setFallbackUsed(true);
        return fallback;
    }

    private WebsiteChatResponseDTO chatWithGemini(WebsiteChatRequestDTO request) throws Exception {
        String prompt = buildPrompt(request);

        Map<String, Object> textPart = Map.of("text", prompt);
        Map<String, Object> content = Map.of("parts", List.of(textPart));

        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("temperature", 0.3);
        generationConfig.put("responseMimeType", "application/json");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("contents", List.of(content));
        payload.put("generationConfig", generationConfig);

        String responseText = restClient.post()
                .uri("/v1beta/models/{model}:generateContent?key={key}", model, apiKey)
                .body(payload)
                .retrieve()
                .body(String.class);

        JsonNode responseNode = objectMapper.readTree(responseText);
        String text = extractText(responseNode);
        JsonNode parsed = objectMapper.readTree(stripCodeFence(text));

        String answer = trimToNull(parsed.path("answer").asText(null));
        if (answer == null) {
            throw new IllegalStateException("Gemini website chatbot returned no answer");
        }

        WebsiteChatResponseDTO response = new WebsiteChatResponseDTO();
        response.setAnswer(sanitizePublicAnswer(answer));
        response.setSuggestions(readSuggestions(parsed.path("suggestions")).stream()
                .map(this::sanitizePublicAnswer)
                .toList());
        return response;
    }

    private String buildPrompt(WebsiteChatRequestDTO request) throws Exception {
        List<WebsiteChatMessageDTO> trimmedHistory = request.getHistory() == null
                ? List.of()
                : request.getHistory().stream().limit(6).toList();

        String currentRole = trimToNull(request.getRole()) == null ? "guest" : request.getRole().trim().toUpperCase(Locale.ROOT);
        String currentPath = trimToNull(request.getCurrentPath()) == null ? "/" : request.getCurrentPath().trim();

        return """
                You are the built-in website assistant for Sevana.
                Answer only about how this website works. Do not answer unrelated general knowledge questions.
                Keep answers concise, practical, and based strictly on the product context below.
                Never invent routes, buttons, user roles, workflows, policies, moderation rules, or integrations that are not in the provided context.
                When guiding the user, mention only public frontend browser routes or visible UI labels.
                Never reveal backend API endpoints, controller paths, internal service URLs, request payloads, or implementation details.
                Never tell users to use internal paths such as /users/profile/me, /users/me, /requirements, /ngos/donate, /getmarketplaceitems, /logistics/routes, /logistics/optimized-route, /verify/{id}, /gamification/me, or /ai/website-chat.
                Prefer phrases like "open the Needs page" or "go to /needs" instead of internal endpoints.
                If the question asks for something not supported by the context, say you are not sure that Sevana supports it and redirect the user to the nearest known page or workflow.
                Prefer navigational answers such as "open this page", "use this button", "this role can do this", or "this page shows this status".
                If the user asks something outside the website, say you can help with Sevana features, accounts, donations, NGOs, logistics, needs, profile, feedback, and admin flows.
                Return strict JSON only:
                {
                  "answer": "short helpful answer",
                  "suggestions": ["short follow-up", "short follow-up", "short follow-up"]
                }

                Website knowledge:
                %s

                Role-specific guide:
                %s

                Current page guide:
                %s

                Current user role:
                %s

                Current path:
                %s

                Recent chat history:
                %s

                User question:
                %s
                """.formatted(
                buildWebsiteKnowledge(),
                buildRoleGuide(currentRole),
                buildPathGuide(currentPath),
                currentRole,
                currentPath,
                objectMapper.writeValueAsString(trimmedHistory),
                request.getMessage().trim());
    }

    private String buildWebsiteKnowledge() {
        return """
                - Public routes:
                  / -> home page
                  /login -> login page
                  /register -> registration page
                - Shared authenticated routes:
                  /profile -> profile page where users can edit username, phone, location, and profile image
                  /complete-profile -> profile completion flow
                - Donor routes and behavior:
                  /ngos -> donor can search NGOs, optionally by location, and view NGO details
                  /ngos/:id -> donor-facing NGO profile/details page
                  /donate/:id -> donor donates directly to one NGO
                  /marketplace/list -> donor lists a public donation on the marketplace
                  /mydonations -> donor sees submitted donations
                  /mydonations/:id -> donation detail view with secure image loading
                  /leaderboard -> donor leaderboard and progress view
                  /needs -> donor browses NGO requirements and can donate against a specific need
                - NGO and ward-member routes and behavior:
                  /incomingdonations -> review incoming donation requests, filter by status, accept or reject pending donations
                  /incomingdonations/:id -> incoming donation details
                  /marketplace -> browse public marketplace items and open item details
                  /marketplace/:id -> marketplace item detail page
                  /logistics -> logistics management page for route planning and delivery status
                  /logistics/:id -> logistics detail page for a donation
                  /needs -> NGO sees uploaded needs and can manage them
                  /upload-need -> NGO posts a new requirement
                  /verification-pending -> waiting state for NGO verification
                - Admin routes and behavior:
                  /verifyngos -> admin reviews NGO verification requests with tabs for all, pending, verified, rejected
                  /verifyngos/ngodetails/:id -> admin sees NGO profile and proof details
                  /allngos -> admin dashboard / all NGOs area
                  /feedback -> admin reviews submitted user feedback
                - Donation form behavior:
                  donors can upload an image, choose category, choose logistics method, provide description, and submit
                  logistics can be Dropoff or Pickup
                  pickup supports map-based pickup point, optional exact pickup date, availability start/end, time preference, and day preference
                  if the donor opened the form from a requirement, the form is tied to that requirement
                  if the donor is listing publicly, AI can suggest matching NGO requirements
                - AI requirement matching behavior:
                  suggestion only, never auto-submits
                  donor can apply an AI suggestion or remove it
                  direct donation to an NGO can restrict suggestions to that NGO's requirements
                - Needs page behavior:
                  shows urgency badges NORMAL, URGENT, SOS
                  shows fulfilled progress and quantity required
                  donors can click Donate Now to donate for a specific requirement
                  NGOs can manage or remove their own requirements from the Needs page
                - Marketplace behavior:
                  donors publicly list items through /marketplace/list
                  NGOs browse /marketplace
                  item cards show category and whether the item is Pickup Required or Drop-off
                - Incoming donation behavior:
                  NGOs can accept or reject pending donations
                  once accepted, logistics delivery status can become ACCEPTED, IN_TRANSIT, DELIVERED, or RECEIVED
                - Logistics behavior:
                  the logistics page can show different route planning views
                  filters can include date range, time preference, and day preference
                  NGOs should set their profile location to use route planning well
                  delivery progress can be updated from the logistics page
                - Profile behavior:
                  users can edit username, phone, location, latitude, longitude, and profile image
                  location matters for nearby NGO search, pickup defaults, and route planning
                - Feedback behavior:
                  non-admin signed-in users can open Submit Feedback from the profile dropdown in the navbar
                  admins review feedback on /feedback
                - Navigation by role:
                  donor navbar links include Find NGOs, My Donations, Leaderboard, Needs
                  NGO navbar links include Incoming Donations, MarketPlace, Logistics, Needs
                  admin navbar links include Verify NGOs, All NGOs, User Feedback
                """;
    }

    private String buildRoleGuide(String role) {
        return switch (role) {
            case "DONOR" -> """
                    - Donors create donations, browse NGO needs, search NGOs, use the leaderboard, and manage their own donation history.
                    - Donors do not verify NGOs or manage incoming donation approvals.
                    - For direct donation, donors open /donate/:id from the NGO list or NGO detail page.
                    - For public donation listing, donors use /marketplace/list.
                    """;
            case "NGO", "WARD_MEMBER" -> """
                    - NGOs manage incoming donations, claim marketplace items, use logistics routing, and create or manage needs.
                    - NGOs can post a need from /upload-need.
                    - NGOs can update delivery progress and plan routes from /logistics.
                    - NGOs do not use the donor leaderboard or verify other NGOs.
                    """;
            case "ADMIN" -> """
                    - Admins review NGO verification requests and user feedback.
                    - Admin answers should focus on verification and moderation screens, not donor donation creation flows.
                    """;
            default -> """
                    - Guests can browse public pages only and should be told to log in or register for protected actions.
                    - Do not imply guests can access protected donation, marketplace, logistics, or admin pages without signing in.
                    """;
        };
    }

    private String buildPathGuide(String currentPath) {
        if (currentPath.startsWith("/donate/")) {
            return """
                    - The user is on a direct donation form for one NGO.
                    - Useful answers here involve pickup vs drop-off, image upload, quantity, availability, and submitting the donation.
                    - If the form came from a need, it may already be tied to a specific requirement.
                    """;
        }
        if (currentPath.startsWith("/marketplace/list")) {
            return """
                    - The user is on the public marketplace listing form.
                    - Useful answers here involve listing an item, logistics choice, AI requirement suggestions, and submitting a public donation.
                    """;
        }
        if (currentPath.startsWith("/logistics")) {
            return """
                    - The user is on logistics or logistics detail pages.
                    - Useful answers here involve route planning modes, schedule filters, pickup routes, and delivery statuses.
                    """;
        }
        if (currentPath.startsWith("/needs")) {
            return """
                    - The user is on the needs page.
                    - Useful answers here involve urgency, fulfilled progress, posting a need, deleting a need, or donating against a specific requirement.
                    """;
        }
        if (currentPath.startsWith("/incomingdonations")) {
            return """
                    - The user is on incoming donations.
                    - Useful answers here involve pending acceptance or rejection, viewing details, and how accepted donations move into logistics statuses.
                    """;
        }
        if (currentPath.startsWith("/marketplace")) {
            return """
                    - The user is on the marketplace or marketplace item details.
                    - Useful answers here involve claiming items, browsing categories, and understanding pickup vs drop-off.
                    """;
        }
        if (currentPath.startsWith("/verifyngos")) {
            return """
                    - The user is on admin NGO verification screens.
                    - Useful answers here involve viewing proof, accepting, rejecting, revoking verification, and verification tabs.
                    """;
        }
        if (currentPath.startsWith("/profile")) {
            return """
                    - The user is on the profile page.
                    - Useful answers here involve editing username, phone, image, and location fields.
                    """;
        }
        return """
                - No special current-page hints. Answer using the general website knowledge and the user's role.
                """;
    }

    private WebsiteChatResponseDTO knownFallbackAnswer(String message, String role, String currentPath) {
        String normalizedMessage = message.toLowerCase(Locale.ROOT);

        WebsiteChatResponseDTO response = new WebsiteChatResponseDTO();

        if (containsAny(normalizedMessage, "donate", "donation", "give item")) {
            response.setAnswer("To donate, sign in as a donor, open Find NGOs for direct donation or use the marketplace listing form for public items. In the donation form you can set pickup or drop-off, availability, and optionally choose an AI-suggested NGO need.");
            response.setSuggestions(List.of("How does the marketplace work?", "What is pickup vs drop-off?", "Where can I see my donations?"));
            return response;
        }

        if (containsAny(normalizedMessage, "marketplace", "claim item")) {
            response.setAnswer("The marketplace is where donors list public items and NGOs browse them. NGOs can open Marketplace, inspect item details, and claim suitable items for their organization.");
            response.setSuggestions(List.of("How do NGOs claim an item?", "What is the AI matching feature?", "Where do donors list public items?"));
            return response;
        }

        if (containsAny(normalizedMessage, "logistics", "route", "pickup route", "delivery status")) {
            response.setAnswer("The Logistics page helps NGOs manage pickup and drop-off records, update delivery status, and generate route plans. It can show single, all, or optimized pickup routes with schedule filters.");
            response.setSuggestions(List.of("Who can access logistics?", "How do route filters work?", "What statuses can be updated?"));
            return response;
        }

        if (containsAny(normalizedMessage, "need", "requirements", "urgency")) {
            response.setAnswer("The Needs page shows NGO requirements with category, urgency, quantity, and fulfillment progress. NGOs can post needs, and donors can browse them and donate against a specific requirement.");
            response.setSuggestions(List.of("How do I post a need?", "Can I donate to a specific requirement?", "What do SOS and URGENT mean?"));
            return response;
        }

        if (containsAny(normalizedMessage, "login", "register", "sign up", "account")) {
            response.setAnswer("Guests can register and log in from the public pages. After signing in, the visible navigation changes based on role: donor, NGO, or admin.");
            response.setSuggestions(List.of("What can a donor do?", "What can an NGO do?", "How does admin verification work?"));
            return response;
        }

        if (containsAny(normalizedMessage, "feedback", "report issue")) {
            response.setAnswer("Non-admin signed-in users can submit feedback from the profile dropdown in the navbar. Admins can review submitted feedback from the admin dashboard area.");
            response.setSuggestions(List.of("Where is the profile menu?", "Who can see feedback?", "How do I update my profile?"));
            return response;
        }

        if (containsAny(normalizedMessage, "leaderboard", "points", "rank")) {
            response.setAnswer("The leaderboard is available to donors and highlights contribution progress and rankings. You can open it from the donor navigation bar.");
            response.setSuggestions(List.of("Where is My Donations?", "What can donors do?", "How do I donate to an NGO?"));
            return response;
        }

        if (containsAny(normalizedMessage, "profile", "location", "edit profile")) {
            response.setAnswer("You can update your profile from the profile menu in the navbar. Location matters for features such as nearby NGO search, pickup defaults, and route planning.");
            response.setSuggestions(List.of("Why does location matter?", "How do I submit feedback?", "What pages use my location?"));
            return response;
        }

        return null;
    }

    private WebsiteChatResponseDTO genericFallbackAnswer(String role, String currentPath) {
        String normalizedRole = trimToNull(role) == null ? "guest" : role.trim().toUpperCase(Locale.ROOT);
        WebsiteChatResponseDTO response = new WebsiteChatResponseDTO();
        response.setAnswer(defaultRoleAnswer(normalizedRole, currentPath));
        response.setSuggestions(defaultSuggestions(normalizedRole));
        return response;
    }

    private String defaultRoleAnswer(String role, String currentPath) {
        String normalizedPath = trimToNull(currentPath) == null ? "/" : currentPath;
        if ("DONOR".equals(role)) {
            return "I can help with donor flows like finding NGOs, donating items, checking needs, marketplace listing, leaderboard, and my donations. Ask about the page you are on or the action you want to complete.";
        }
        if ("NGO".equals(role) || "WARD_MEMBER".equals(role)) {
            return "I can help with NGO flows like incoming donations, marketplace claims, logistics, needs management, and profile updates. Ask what you want to do in Sevana.";
        }
        if ("ADMIN".equals(role)) {
            return "I can help with admin flows like NGO verification, reviewing all NGOs, and checking user feedback.";
        }
        if (normalizedPath.startsWith("/login") || normalizedPath.startsWith("/register")) {
            return "I can explain how to sign up, log in, and what each user role can do after entering Sevana.";
        }
        return "I can answer questions about this website: accounts, NGOs, donations, needs, marketplace, logistics, profiles, feedback, and admin tools.";
    }

    private List<String> defaultSuggestions(String role) {
        Set<String> suggestions = new LinkedHashSet<>();
        suggestions.add("How do I donate an item?");
        suggestions.add("What is the marketplace?");
        suggestions.add("How do needs work?");
        if ("NGO".equals(role) || "WARD_MEMBER".equals(role)) {
            suggestions.add("How does logistics work?");
        }
        if ("ADMIN".equals(role)) {
            suggestions.add("How do I verify NGOs?");
        }
        return new ArrayList<>(suggestions).subList(0, Math.min(3, suggestions.size()));
    }

    private List<String> readSuggestions(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of("How do I donate an item?", "What is the marketplace?", "How do needs work?");
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            String value = trimToNull(item.asText(null));
            if (value != null) {
                values.add(value);
            }
        }
        if (values.isEmpty()) {
            values.add("How do I donate an item?");
            values.add("What is the marketplace?");
            values.add("How do needs work?");
        }
        return values.stream().distinct().limit(3).toList();
    }

    private String sanitizePublicAnswer(String answer) {
        String sanitized = answer;
        sanitized = sanitized.replace("/users/profile/me", "/profile");
        sanitized = sanitized.replace("/users/me", "/profile");
        sanitized = sanitized.replace("/users/", "/profile");
        sanitized = sanitized.replace("/requirements", "/needs");
        sanitized = sanitized.replace("/ngos/donate", "the donation form");
        sanitized = sanitized.replace("/getmarketplaceitems", "/marketplace");
        sanitized = sanitized.replace("/logistics/routes", "/logistics");
        sanitized = sanitized.replace("/logistics/optimized-route", "/logistics");
        sanitized = sanitized.replace("/gamification/me", "/leaderboard");
        sanitized = sanitized.replace("/verify/{id}", "/verifyngos");
        sanitized = sanitized.replace("/verify/", "/verifyngos");
        sanitized = sanitized.replace("/ai/website-chat", "the Website Help chatbot");
        sanitized = sanitized.replace("backend endpoint", "page");
        sanitized = sanitized.replace("API endpoint", "page");
        return sanitized;
    }

    private String extractText(JsonNode responseNode) {
        if (responseNode == null) {
            throw new IllegalStateException("Gemini response body was empty");
        }

        JsonNode candidatesNode = responseNode.path("candidates");
        if (!candidatesNode.isArray() || candidatesNode.isEmpty()) {
            throw new IllegalStateException("Gemini response did not include candidates");
        }

        JsonNode partsNode = candidatesNode.get(0).path("content").path("parts");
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

        String text = textBuilder.toString().trim();
        if (text.isEmpty()) {
            throw new IllegalStateException("Gemini response text was empty");
        }
        return text;
    }

    private String stripCodeFence(String value) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.startsWith("```")) {
            trimmed = trimmed.replaceFirst("^```(?:json)?", "").replaceFirst("```$", "").trim();
        }
        return trimmed;
    }

    private boolean containsAny(String value, String... words) {
        for (String word : words) {
            if (value.contains(word)) {
                return true;
            }
        }
        return false;
    }

    private boolean isAiEnabled() {
        return aiEnabled && "gemini".equalsIgnoreCase(provider) && !apiKey.isBlank();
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
