package com.project.Sevana.DTO.logistics;

import java.util.ArrayList;
import java.util.List;

import lombok.Data;

@Data
public class LogisticsRoutePlanDTO {
    private String mode;
    private String hubLocation;
    private Double hubLatitude;
    private Double hubLongitude;
    private Integer stopCount;
    private Integer routeCount;
    private Double totalDistanceKm;
    private Double totalDurationMinutes;
    private List<LogisticsRouteSegmentDTO> routes = new ArrayList<>();
}
