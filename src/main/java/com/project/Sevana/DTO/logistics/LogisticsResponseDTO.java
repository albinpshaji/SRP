package com.project.Sevana.DTO.logistics;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class LogisticsResponseDTO {
    private Long logisticsid;
    private Long donationId;
    private String donationTitle;
    private String donationStatus;
    private String category;
    private String donorUsername;
    private String method;
    private String addressLine;
    private Double pickupLatitude;
    private Double pickupLongitude;
    private LocalDateTime pickupdate;
    private LocalDateTime availabilityStart;
    private LocalDateTime availabilityEnd;
    private String timePreference;
    private String dayPreference;
    private String deliverystatus;
    private LocalDateTime createdAt;
    
    //to display who updated it, we can also extract their username if desired
    private String updatedByUsername;
}
