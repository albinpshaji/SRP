package com.project.Sevana.service.ai;

import java.util.List;

public record AiRequirementRankResult(
        Long requirementId,
        Integer score,
        String confidence,
        List<String> reasons,
        String fitSummary,
        List<String> missingInfo) {
}
