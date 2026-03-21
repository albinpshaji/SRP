package com.project.Sevana.DTO.logistics;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class LogisticsDTO {
    private String method;
    private String address_line;
    private LocalDateTime pickupdate;
    private LocalDateTime availabilityStart;
    private LocalDateTime availabilityEnd;
    private String timePreference;
    private String dayPreference;
    private String deliverystatus;
    private Double pickupLatitude;
    private Double pickupLongitude;
}
