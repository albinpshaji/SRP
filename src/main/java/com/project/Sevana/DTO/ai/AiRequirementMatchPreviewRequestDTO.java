package com.project.Sevana.DTO.ai;

import lombok.Data;

@Data
public class AiRequirementMatchPreviewRequestDTO {
    private String title;
    private String category;
    private String description;
    private Double pickupLatitude;
    private Double pickupLongitude;
    private Long ngoId;
}
