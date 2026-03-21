package com.project.Sevana.service.ai;

import java.util.ArrayList;
import java.util.List;

public record AiRequirementCandidate(
        Long requirementId,
        Long ngoUserId,
        String ngoUsername,
        String ngoLocation,
        String requirementTitle,
        String category,
        String urgency,
        Integer quantity,
        Integer fulfilledQuantity,
        Double distanceKm,
        double deterministicScore,
        List<String> deterministicReasons,
        String fallbackSummary,
        List<String> fallbackMissingInfo,
        String requirementDescriptionSnippet) {

    public AiRequirementCandidate {
        deterministicReasons = deterministicReasons == null ? List.of() : List.copyOf(deterministicReasons);
        fallbackMissingInfo = fallbackMissingInfo == null ? List.of() : List.copyOf(fallbackMissingInfo);
    }

    public List<String> promptReasons() {
        return new ArrayList<>(deterministicReasons);
    }
}
