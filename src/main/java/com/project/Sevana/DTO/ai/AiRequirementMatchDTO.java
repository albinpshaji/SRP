package com.project.Sevana.DTO.ai;

import java.util.ArrayList;
import java.util.List;

import lombok.Data;

@Data
public class AiRequirementMatchDTO {
    private Long requirementId;
    private Long ngoUserId;
    private String ngoUsername;
    private String ngoLocation;
    private String requirementTitle;
    private String category;
    private String urgency;
    private Integer quantity;
    private Integer fulfilledQuantity;
    private Integer score;
    private String confidence;
    private Double distanceKm;
    private List<String> reasons = new ArrayList<>();
    private String fitSummary;
    private List<String> missingInfo = new ArrayList<>();
}
