package com.project.Sevana.DTO.logistics;

import java.util.ArrayList;
import java.util.List;

import lombok.Data;

@Data
public class OptimizedRouteResponseDTO {
    private String hubLocation;
    private Double hubLatitude;
    private Double hubLongitude;
    private Integer stopCount;
    private Double totalDistanceKm;
    private Double totalDurationMinutes;
    private List<RoutePointDTO> path = new ArrayList<>();
    private List<OptimizedRouteStopDTO> stops = new ArrayList<>();
}
