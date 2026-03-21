package com.project.Sevana.config.controller.ai;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.project.Sevana.DTO.ai.AiRequirementMatchPreviewRequestDTO;
import com.project.Sevana.DTO.ai.AiRequirementMatchPreviewResponseDTO;
import com.project.Sevana.service.ai.AiMatchingService;

@RestController
public class AiMatchingController {

    private final AiMatchingService aiMatchingService;

    public AiMatchingController(AiMatchingService aiMatchingService) {
        this.aiMatchingService = aiMatchingService;
    }

    @PostMapping("/ai/recommendations/requirements/preview")
    @PreAuthorize("hasAuthority('DONOR')")
    public ResponseEntity<AiRequirementMatchPreviewResponseDTO> previewRequirementMatches(
            @RequestBody AiRequirementMatchPreviewRequestDTO request) {
        return ResponseEntity.ok(aiMatchingService.previewRequirementMatches(request));
    }
}
