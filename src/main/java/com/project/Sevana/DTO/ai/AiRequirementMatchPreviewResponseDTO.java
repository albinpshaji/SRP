package com.project.Sevana.DTO.ai;

import java.util.ArrayList;
import java.util.List;

import lombok.Data;

@Data
public class AiRequirementMatchPreviewResponseDTO {
    private boolean fallbackUsed;
    private boolean rateLimited;
    private Long retryAfterSeconds;
    private List<AiRequirementMatchDTO> matches = new ArrayList<>();
}
