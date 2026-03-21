package com.project.Sevana.service.ai;

import java.util.List;

import com.project.Sevana.DTO.AiRequirementMatchPreviewRequestDTO;

public interface AiClient {
    boolean isEnabled();

    List<AiRequirementRankResult> rankRequirementMatches(
            AiRequirementMatchPreviewRequestDTO request,
            List<AiRequirementCandidate> candidates);
}
