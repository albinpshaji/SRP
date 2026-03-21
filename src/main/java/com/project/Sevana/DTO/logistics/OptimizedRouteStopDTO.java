package com.project.Sevana.DTO.logistics;

import java.time.LocalDateTime;

import lombok.Data;

@Data
public class OptimizedRouteStopDTO {
    private Integer sequence;
    private Long logisticsId;
    private Long donationId;
    private String donationTitle;
    private String donorUsername;
    private String addressLine;
    private Double latitude;
    private Double longitude;
    private LocalDateTime availabilityStart;
    private LocalDateTime availabilityEnd;
    private String timePreference;
    private String dayPreference;
}
