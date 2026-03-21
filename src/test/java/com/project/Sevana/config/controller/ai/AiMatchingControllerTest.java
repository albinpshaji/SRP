package com.project.Sevana.config.controller.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.project.Sevana.DTO.ai.AiRequirementMatchDTO;
import com.project.Sevana.DTO.ai.AiRequirementMatchPreviewRequestDTO;
import com.project.Sevana.DTO.ai.AiRequirementMatchPreviewResponseDTO;
import com.project.Sevana.repo.Ngorequirementrepo;
import com.project.Sevana.service.ai.AiMatchingService;
import com.project.Sevana.service.ai.AiClient;
import com.project.Sevana.service.ai.AiRequirementCandidate;
import com.project.Sevana.service.ai.AiRequirementRankResult;

class AiMatchingControllerTest {

    @Test
    void returnsPreviewMatchesPayload() {
        Ngorequirementrepo repo = (Ngorequirementrepo) Proxy.newProxyInstance(
                Ngorequirementrepo.class.getClassLoader(),
                new Class<?>[]{Ngorequirementrepo.class},
                (proxy, method, args) -> {
                    if ("findActiveOpenRequirements".equals(method.getName())) {
                        return List.of();
                    }
                    if ("toString".equals(method.getName())) {
                        return "FakeNgorequirementrepo";
                    }
                    throw new UnsupportedOperationException();
                });

        AiClient aiClient = new AiClient() {
            @Override
            public boolean isEnabled() {
                return false;
            }

            @Override
            public List<AiRequirementRankResult> rankRequirementMatches(
                    AiRequirementMatchPreviewRequestDTO request,
                    List<AiRequirementCandidate> candidates) {
                return List.of();
            }
        };

        AiMatchingService aiMatchingService = new AiMatchingService(repo, aiClient) {
            @Override
            public AiRequirementMatchPreviewResponseDTO previewRequirementMatches(AiRequirementMatchPreviewRequestDTO request) {
                AiRequirementMatchDTO match = new AiRequirementMatchDTO();
                match.setRequirementId(44L);
                match.setRequirementTitle("Rice packs");
                match.setNgoUsername("Hope Center");
                match.setScore(92);

                AiRequirementMatchPreviewResponseDTO response = new AiRequirementMatchPreviewResponseDTO();
                response.setFallbackUsed(true);
                response.setMatches(List.of(match));
                return response;
            }
        };

        AiMatchingController controller = new AiMatchingController(aiMatchingService);

        ResponseEntity<AiRequirementMatchPreviewResponseDTO> response = controller.previewRequirementMatches(new AiRequirementMatchPreviewRequestDTO());

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getBody().isFallbackUsed());
        assertEquals(44L, response.getBody().getMatches().get(0).getRequirementId());
    }
}
