package com.project.Sevana.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;

import com.project.Sevana.DTO.AiRequirementMatchPreviewRequestDTO;
import com.project.Sevana.DTO.AiRequirementMatchPreviewResponseDTO;
import com.project.Sevana.model.Requirements;
import com.project.Sevana.model.Users;
import com.project.Sevana.repo.Ngorequirementrepo;
import com.project.Sevana.service.ai.AiClient;
import com.project.Sevana.service.ai.AiRequirementCandidate;
import com.project.Sevana.service.ai.AiRequirementRankResult;

class AiMatchingServiceTest {

    private final GeometryFactory geometryFactory = new GeometryFactory();
    private List<Requirements> repositoryRequirements;
    private boolean aiEnabled;
    private List<AiRequirementRankResult> aiResults;
    private RuntimeException aiFailure;

    private AiMatchingService aiMatchingService;

    @BeforeEach
    void setUp() {
        repositoryRequirements = List.of();
        aiEnabled = false;
        aiResults = List.of();
        aiFailure = null;

        Ngorequirementrepo ngorequirementrepo = (Ngorequirementrepo) Proxy.newProxyInstance(
                Ngorequirementrepo.class.getClassLoader(),
                new Class<?>[]{Ngorequirementrepo.class},
                (proxy, method, args) -> {
                    if ("findActiveOpenRequirements".equals(method.getName())) {
                        Long ngoId = args == null ? null : (Long) args[0];
                        if (ngoId == null) {
                            return repositoryRequirements;
                        }
                        return repositoryRequirements.stream()
                                .filter(requirement -> requirement.getUser().getUserid().equals(ngoId))
                                .toList();
                    }
                    if ("toString".equals(method.getName())) {
                        return "FakeNgorequirementrepo";
                    }
                    throw new UnsupportedOperationException("Method not used in test: " + method.getName());
                });

        AiClient aiClient = new AiClient() {
            @Override
            public boolean isEnabled() {
                return aiEnabled;
            }

            @Override
            public List<AiRequirementRankResult> rankRequirementMatches(
                    AiRequirementMatchPreviewRequestDTO request,
                    List<AiRequirementCandidate> candidates) {
                if (aiFailure != null) {
                    throw aiFailure;
                }
                return aiResults;
            }
        };

        aiMatchingService = new AiMatchingService(ngorequirementrepo, aiClient);
    }

    @Test
    void usesGeminiRankingWhenProviderResponseIsValid() {
        repositoryRequirements = List.of(
                requirement(1L, 101L, "Hope Center", "VERIFIED", "Food parcels", "Food", "Rice and lentils", Requirements.Urgency.SOS, 6.0, 80.2),
                requirement(2L, 102L, "Shelter Aid", "VERIFIED", "Blankets", "Clothes", "Warm blankets", Requirements.Urgency.URGENT, 8.0, 81.0)
        );
        aiEnabled = true;
        aiResults = List.of(
                new AiRequirementRankResult(2L, 95, "HIGH", List.of("Strong clothing fit"), "Best fit overall", List.of()),
                new AiRequirementRankResult(1L, 80, "MEDIUM", List.of("Urgent food request"), "Still relevant", List.of("Confirm quantity"))
        );

        AiRequirementMatchPreviewResponseDTO response = aiMatchingService.previewRequirementMatches(request(null));

        assertFalse(response.isFallbackUsed());
        assertEquals(List.of(2L, 1L), response.getMatches().stream().map(match -> match.getRequirementId()).toList());
        assertEquals("HIGH", response.getMatches().get(0).getConfidence());
    }

    @Test
    void fallsBackWhenGeminiReturnsUnknownRequirementId() {
        repositoryRequirements = List.of(
                requirement(1L, 101L, "Hope Center", "VERIFIED", "Food parcels", "Food", "Rice and lentils", Requirements.Urgency.SOS, 6.0, 80.2),
                requirement(2L, 102L, "Shelter Aid", "VERIFIED", "Blankets", "Clothes", "Warm blankets", Requirements.Urgency.URGENT, 8.0, 81.0)
        );
        aiEnabled = true;
        aiResults = List.of(new AiRequirementRankResult(999L, 92, "HIGH", List.of("Invented result"), "Invalid output", List.of()));

        AiRequirementMatchPreviewResponseDTO response = aiMatchingService.previewRequirementMatches(request(null));

        assertTrue(response.isFallbackUsed());
        assertEquals(1L, response.getMatches().get(0).getRequirementId());
    }

    @Test
    void restrictsCandidatesToSpecifiedNgo() {
        repositoryRequirements = List.of(
                requirement(5L, 400L, "Single NGO", "PENDING", "Medicine kits", "Medicine", "First aid supplies", Requirements.Urgency.URGENT, 9.1, 76.5),
                requirement(6L, 401L, "Different NGO", "VERIFIED", "Rice packs", "Food", "Dry goods", Requirements.Urgency.NORMAL, 9.2, 76.6)
        );
        aiEnabled = false;

        AiRequirementMatchPreviewResponseDTO response = aiMatchingService.previewRequirementMatches(request(400L));

        assertTrue(response.isFallbackUsed());
        assertEquals(1, response.getMatches().size());
        assertEquals(400L, response.getMatches().get(0).getNgoUserId());
    }

    @Test
    void ranksExactCategoryAndTextOverlapAheadOfLooseMatch() {
        repositoryRequirements = List.of(
                requirement(1L, 101L, "Hope Center", "VERIFIED", "Rice packs", "Food", "Rice and dry ration support", Requirements.Urgency.NORMAL, 10.0, 76.0),
                requirement(2L, 102L, "Shelter Aid", "VERIFIED", "Used laptops", "Electronics", "School laptops", Requirements.Urgency.SOS, 10.2, 76.2)
        );
        aiEnabled = false;

        AiRequirementMatchPreviewResponseDTO response = aiMatchingService.previewRequirementMatches(request(null));

        assertEquals(1L, response.getMatches().get(0).getRequirementId());
        assertEquals("MEDIUM", response.getMatches().get(0).getConfidence());
    }

    private AiRequirementMatchPreviewRequestDTO request(Long ngoId) {
        AiRequirementMatchPreviewRequestDTO request = new AiRequirementMatchPreviewRequestDTO();
        request.setTitle("Rice bags");
        request.setCategory("Food");
        request.setDescription("Sealed rice bags for families in need");
        request.setPickupLatitude(10.0);
        request.setPickupLongitude(76.0);
        request.setNgoId(ngoId);
        return request;
    }

    private Requirements requirement(
            Long requirementId,
            Long ngoUserId,
            String ngoUsername,
            String verificationStatus,
            String title,
            String category,
            String description,
            Requirements.Urgency urgency,
            Double latitude,
            Double longitude) {
        Users ngo = new Users();
        ngo.setUserid(ngoUserId);
        ngo.setUsername(ngoUsername);
        ngo.setLocation("Test location");
        ngo.setIsverified(verificationStatus);
        ngo.setLocationPoint(point(latitude, longitude));

        Requirements requirement = new Requirements();
        requirement.setRequirementid(requirementId);
        requirement.setUser(ngo);
        requirement.setTitle(title);
        requirement.setCategory(category);
        requirement.setDescription(description);
        requirement.setUrgency(urgency);
        requirement.setQuantity(100);
        requirement.setFulfilledQuantity(10);
        requirement.setIsActive(true);
        return requirement;
    }

    private Point point(Double latitude, Double longitude) {
        Point point = geometryFactory.createPoint(new Coordinate(longitude, latitude));
        point.setSRID(4326);
        return point;
    }
}
