package com.project.Sevana.DTO.logistics;

import java.util.ArrayList;
import java.util.List;

import lombok.Data;

@Data
public class LogisticsRouteSegmentDTO {
    private String routeKey;
    private String label;
    private Long logisticsId;
    private Double totalDistanceKm;
    private Double totalDurationMinutes;
    private List<RoutePointDTO> path = new ArrayList<>();
    private List<OptimizedRouteStopDTO> stops = new ArrayList<>();
}
