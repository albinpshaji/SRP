package com.project.Sevana.service.logistics;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.time.LocalDateTime;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import jakarta.transaction.Transactional;

import com.project.Sevana.DTO.logistics.LogisticsDTO;
import com.project.Sevana.DTO.logistics.LogisticsRoutePlanDTO;
import com.project.Sevana.DTO.logistics.LogisticsRouteSegmentDTO;
import com.project.Sevana.DTO.logistics.LogisticsResponseDTO;
import com.project.Sevana.DTO.logistics.OptimizedRouteResponseDTO;
import com.project.Sevana.DTO.logistics.OptimizedRouteStopDTO;
import com.project.Sevana.DTO.logistics.RoutePointDTO;
import com.project.Sevana.model.Logistics;
import com.project.Sevana.model.Donations;
import com.project.Sevana.model.Users;
import com.project.Sevana.repo.Logisticsrepo;
import com.project.Sevana.repo.Userrepo;
import java.util.stream.Collectors;

@Service
public class Logisticsservice {

    private final Logisticsrepo logisticsrepo;
    private final Userrepo userrepo;
    private final RoutingService routingService;

    @Autowired
    public Logisticsservice(Logisticsrepo logisticsrepo, Userrepo userrepo, RoutingService routingService) {
        this.logisticsrepo = logisticsrepo;
        this.userrepo = userrepo;
        this.routingService = routingService;
    }

    Users getAuthenticatedUser() {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return userrepo.findByUsername(username);
    }

    
    @Transactional
    public List<LogisticsResponseDTO> getLogisticsForNgo() {
        String username = getAuthenticatedUser().getUsername();
        List<Logistics> logisticsList = logisticsrepo.findByDonationRecipientUsername(username);
        
        return logisticsList.stream().map(logistics -> {
            LogisticsResponseDTO dto = new LogisticsResponseDTO();
            dto.setLogisticsid(logistics.getLogisticsid());
            dto.setMethod(logistics.getMethod());
            dto.setAddressLine(logistics.getAddressLine());
            dto.setPickupLatitude(logistics.getPickupLatitude());
            dto.setPickupLongitude(logistics.getPickupLongitude());
            dto.setPickupdate(logistics.getPickupdate());
            dto.setAvailabilityStart(logistics.getAvailabilityStart());
            dto.setAvailabilityEnd(logistics.getAvailabilityEnd());
            dto.setTimePreference(logistics.getTimePreference());
            dto.setDayPreference(logistics.getDayPreference());
            dto.setDeliverystatus(logistics.getDeliverystatus());
            dto.setCreatedAt(logistics.getCreatedAt());
            
            if (logistics.getUpdatedBy() != null) {
                dto.setUpdatedByUsername(logistics.getUpdatedBy().getUsername());
            }
            
            Donations donation = logistics.getDonation();
            if (donation != null) {
                dto.setDonationId(donation.getDonationid());
                dto.setDonationTitle(donation.getTitle());
                dto.setDonationStatus(donation.getStatus());
                dto.setCategory(donation.getCategory());
                if (donation.getDonor() != null) {
                    dto.setDonorUsername(donation.getDonor().getUsername());
                }
            }
            return dto;
        }).collect(Collectors.toList());
    }

    
    @Transactional
    public String updateDeliveryStatus(Long id, LogisticsDTO dto) {
        Logistics logistics = logisticsrepo.findById(id).orElse(null);
        if (logistics == null) return "notfound";

        Users updatedBy = getAuthenticatedUser();

        if (dto.getDeliverystatus() != null) {
            logistics.setDeliverystatus(dto.getDeliverystatus().toUpperCase());
        }
        logistics.setUpdatedBy(updatedBy);
        logisticsrepo.save(logistics);
        return "success";
    }

    @Transactional
    public OptimizedRouteResponseDTO getOptimizedPickupRoute() {
        Users ngo = getAuthenticatedUserWithLocation();
        if (ngo == null || ngo.getLatitude() == null || ngo.getLongitude() == null) {
            throw new IllegalArgumentException("Set your NGO location before calculating routes");
        }

        List<Logistics> logisticsList = logisticsrepo.findByDonationRecipientUsername(ngo.getUsername());
        List<RouteStopCandidate> pickupStops = logisticsList.stream()
                .filter(this::isRoutablePickup)
                .map(this::toRouteStopCandidate)
                .collect(Collectors.toList());

        if (pickupStops.isEmpty()) {
            OptimizedRouteResponseDTO response = new OptimizedRouteResponseDTO();
            response.setHubLocation(ngo.getLocation());
            response.setHubLatitude(ngo.getLatitude());
            response.setHubLongitude(ngo.getLongitude());
            response.setStopCount(0);
            response.setTotalDistanceKm(0d);
            response.setTotalDurationMinutes(0d);
            return response;
        }

        List<RoutePointDTO> matrixPoints = new ArrayList<>();
        matrixPoints.add(new RoutePointDTO(ngo.getLatitude(), ngo.getLongitude()));
        pickupStops.forEach(stop -> matrixPoints.add(new RoutePointDTO(stop.latitude(), stop.longitude())));

        double[][] durationMatrix = routingService.getDurationMatrix(matrixPoints);
        List<Integer> orderedStopIndexes = buildNearestNeighborOrder(durationMatrix, pickupStops.size());

        List<RoutePointDTO> orderedRoutePoints = new ArrayList<>();
        orderedRoutePoints.add(new RoutePointDTO(ngo.getLatitude(), ngo.getLongitude()));
        List<OptimizedRouteStopDTO> orderedStops = new ArrayList<>();

        int sequence = 1;
        for (Integer matrixIndex : orderedStopIndexes) {
            RouteStopCandidate stop = pickupStops.get(matrixIndex - 1);
            orderedRoutePoints.add(new RoutePointDTO(stop.latitude(), stop.longitude()));

            OptimizedRouteStopDTO dto = new OptimizedRouteStopDTO();
            dto.setSequence(sequence++);
            dto.setLogisticsId(stop.logisticsId());
            dto.setDonationId(stop.donationId());
            dto.setDonationTitle(stop.donationTitle());
            dto.setDonorUsername(stop.donorUsername());
            dto.setAddressLine(stop.addressLine());
            dto.setLatitude(stop.latitude());
            dto.setLongitude(stop.longitude());
            orderedStops.add(dto);
        }
        orderedRoutePoints.add(new RoutePointDTO(ngo.getLatitude(), ngo.getLongitude()));

        RoutingService.RouteResult route = routingService.getRoadRoute(orderedRoutePoints);

        OptimizedRouteResponseDTO response = new OptimizedRouteResponseDTO();
        response.setHubLocation(ngo.getLocation());
        response.setHubLatitude(ngo.getLatitude());
        response.setHubLongitude(ngo.getLongitude());
        response.setStopCount(orderedStops.size());
        response.setTotalDistanceKm(roundToOneDecimal(route.distanceMeters() / 1000d));
        response.setTotalDurationMinutes(roundToOneDecimal(route.durationSeconds() / 60d));
        response.setPath(route.path());
        response.setStops(orderedStops);
        return response;
    }

    @Transactional
    public LogisticsRoutePlanDTO getRoutePlan(String mode, Long logisticsId, LocalDateTime from, LocalDateTime to,
            String timePreference, String dayPreference) {
        Users ngo = getAuthenticatedUserWithLocation();
        if (ngo == null || ngo.getLatitude() == null || ngo.getLongitude() == null) {
            throw new IllegalArgumentException("Set your NGO location before calculating routes");
        }

        String normalizedMode = mode == null || mode.isBlank() ? "OPTIMIZED" : mode.trim().toUpperCase();
        String normalizedTimePreference = normalizeTimePreference(timePreference);
        String normalizedDayPreference = normalizeDayPreference(dayPreference);

        List<Logistics> routableLogistics = logisticsrepo.findByDonationRecipientUsername(ngo.getUsername()).stream()
                .filter(this::isRoutablePickup)
                .collect(Collectors.toList());

        List<RouteStopCandidate> allPickupStops = routableLogistics.stream()
                .map(this::toRouteStopCandidate)
                .collect(Collectors.toList());

        LogisticsRoutePlanDTO plan = buildEmptyPlan(normalizedMode, ngo);
        if (allPickupStops.isEmpty()) {
            return plan;
        }

        if ("SINGLE".equals(normalizedMode)) {
            return buildSingleRoutePlan(plan, ngo, allPickupStops, logisticsId);
        }

        List<RouteStopCandidate> pickupStops = routableLogistics.stream()
                .filter(logistics -> matchesSchedule(logistics, from, to, normalizedTimePreference, normalizedDayPreference))
                .map(this::toRouteStopCandidate)
                .collect(Collectors.toList());

        if (pickupStops.isEmpty()) {
            return plan;
        }

        switch (normalizedMode) {
            case "ALL":
                return buildAllRoutesPlan(plan, ngo, pickupStops);
            default:
                return buildOptimizedRoutePlan(plan, ngo, pickupStops);
        }
    }

    private Users getAuthenticatedUserWithLocation() {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return userrepo.findProfileByUsername(username);
    }

    private List<Integer> buildNearestNeighborOrder(double[][] durationMatrix, int stopCount) {
        List<Integer> order = new ArrayList<>();
        Set<Integer> remaining = new HashSet<>();
        for (int index = 1; index <= stopCount; index++) {
            remaining.add(index);
        }

        int current = 0;
        while (!remaining.isEmpty()) {
            int next = -1;
            double bestDuration = Double.POSITIVE_INFINITY;
            for (Integer candidate : remaining) {
                double duration = durationMatrix[current][candidate];
                if (duration < bestDuration) {
                    bestDuration = duration;
                    next = candidate;
                }
            }
            if (next == -1) {
                break;
            }
            order.add(next);
            remaining.remove(next);
            current = next;
        }
        return order;
    }

    private RouteStopCandidate toRouteStopCandidate(Logistics logistics) {
        Donations donation = logistics.getDonation();
        String donorUsername = donation.getDonor() != null ? donation.getDonor().getUsername() : "Unknown donor";
        return new RouteStopCandidate(
                logistics.getLogisticsid(),
                donation.getDonationid(),
                donation.getTitle(),
                donorUsername,
                logistics.getAddressLine(),
                logistics.getPickupLatitude(),
                logistics.getPickupLongitude(),
                logistics.getAvailabilityStart(),
                logistics.getAvailabilityEnd(),
                logistics.getTimePreference(),
                logistics.getDayPreference());
    }

    private boolean isRoutablePickup(Logistics logistics) {
        if (logistics == null || logistics.getDonation() == null) {
            return false;
        }

        if (!"Pickup".equalsIgnoreCase(logistics.getMethod())) {
            return false;
        }

        if (logistics.getPickupLatitude() == null || logistics.getPickupLongitude() == null) {
            return false;
        }

        if (logistics.getDonation().getStatus() == null || !"ACCEPTED".equalsIgnoreCase(logistics.getDonation().getStatus())) {
            return false;
        }

        return logistics.getDeliverystatus() == null
                || (!"DELIVERED".equalsIgnoreCase(logistics.getDeliverystatus())
                && !"RECEIVED".equalsIgnoreCase(logistics.getDeliverystatus()));
    }

    private double roundToOneDecimal(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private LogisticsRoutePlanDTO buildEmptyPlan(String mode, Users ngo) {
        LogisticsRoutePlanDTO plan = new LogisticsRoutePlanDTO();
        plan.setMode(mode);
        plan.setHubLocation(ngo.getLocation());
        plan.setHubLatitude(ngo.getLatitude());
        plan.setHubLongitude(ngo.getLongitude());
        plan.setStopCount(0);
        plan.setRouteCount(0);
        plan.setTotalDistanceKm(0d);
        plan.setTotalDurationMinutes(0d);
        return plan;
    }

    private LogisticsRoutePlanDTO buildOptimizedRoutePlan(LogisticsRoutePlanDTO plan, Users ngo, List<RouteStopCandidate> pickupStops) {
        List<RoutePointDTO> matrixPoints = new ArrayList<>();
        matrixPoints.add(new RoutePointDTO(ngo.getLatitude(), ngo.getLongitude()));
        pickupStops.forEach(stop -> matrixPoints.add(new RoutePointDTO(stop.latitude(), stop.longitude())));

        double[][] durationMatrix = routingService.getDurationMatrix(matrixPoints);
        List<Integer> orderedStopIndexes = buildNearestNeighborOrder(durationMatrix, pickupStops.size());

        List<RoutePointDTO> orderedRoutePoints = new ArrayList<>();
        orderedRoutePoints.add(new RoutePointDTO(ngo.getLatitude(), ngo.getLongitude()));

        LogisticsRouteSegmentDTO segment = new LogisticsRouteSegmentDTO();
        segment.setRouteKey("optimized");
        segment.setLabel("Optimized pickup trip");

        int sequence = 1;
        for (Integer matrixIndex : orderedStopIndexes) {
            RouteStopCandidate stop = pickupStops.get(matrixIndex - 1);
            orderedRoutePoints.add(new RoutePointDTO(stop.latitude(), stop.longitude()));
            segment.getStops().add(toStopDto(stop, sequence++));
        }
        orderedRoutePoints.add(new RoutePointDTO(ngo.getLatitude(), ngo.getLongitude()));

        RoutingService.RouteResult route = routingService.getRoadRoute(orderedRoutePoints);
        segment.setPath(route.path());
        segment.setTotalDistanceKm(roundToOneDecimal(route.distanceMeters() / 1000d));
        segment.setTotalDurationMinutes(roundToOneDecimal(route.durationSeconds() / 60d));

        plan.getRoutes().add(segment);
        plan.setStopCount(segment.getStops().size());
        plan.setRouteCount(1);
        plan.setTotalDistanceKm(segment.getTotalDistanceKm());
        plan.setTotalDurationMinutes(segment.getTotalDurationMinutes());
        return plan;
    }

    private LogisticsRoutePlanDTO buildAllRoutesPlan(LogisticsRoutePlanDTO plan, Users ngo, List<RouteStopCandidate> pickupStops) {
        double totalDistance = 0d;
        double totalDuration = 0d;

        int sequence = 1;
        for (RouteStopCandidate stop : pickupStops) {
            LogisticsRouteSegmentDTO segment = new LogisticsRouteSegmentDTO();
            segment.setRouteKey("logistics-" + stop.logisticsId());
            segment.setLabel(stop.donationTitle());
            segment.setLogisticsId(stop.logisticsId());
            segment.getStops().add(toStopDto(stop, sequence++));

            RoutingService.RouteResult route = routingService.getRoadRoute(List.of(
                    new RoutePointDTO(ngo.getLatitude(), ngo.getLongitude()),
                    new RoutePointDTO(stop.latitude(), stop.longitude()),
                    new RoutePointDTO(ngo.getLatitude(), ngo.getLongitude())
            ));
            segment.setPath(route.path());
            segment.setTotalDistanceKm(roundToOneDecimal(route.distanceMeters() / 1000d));
            segment.setTotalDurationMinutes(roundToOneDecimal(route.durationSeconds() / 60d));

            totalDistance += segment.getTotalDistanceKm();
            totalDuration += segment.getTotalDurationMinutes();
            plan.getRoutes().add(segment);
        }

        plan.setStopCount(pickupStops.size());
        plan.setRouteCount(plan.getRoutes().size());
        plan.setTotalDistanceKm(roundToOneDecimal(totalDistance));
        plan.setTotalDurationMinutes(roundToOneDecimal(totalDuration));
        return plan;
    }

    private LogisticsRoutePlanDTO buildSingleRoutePlan(LogisticsRoutePlanDTO plan, Users ngo, List<RouteStopCandidate> pickupStops, Long logisticsId) {
        RouteStopCandidate stop = pickupStops.stream()
                .filter(candidate -> logisticsId != null && candidate.logisticsId().equals(logisticsId))
                .findFirst()
                .or(() -> pickupStops.stream().findFirst())
                .orElseThrow(() -> new IllegalArgumentException("No pickup route found for the selected donation"));

        LogisticsRouteSegmentDTO segment = new LogisticsRouteSegmentDTO();
        segment.setRouteKey("logistics-" + stop.logisticsId());
        segment.setLabel(stop.donationTitle());
        segment.setLogisticsId(stop.logisticsId());
        segment.getStops().add(toStopDto(stop, 1));

        RoutingService.RouteResult route = routingService.getRoadRoute(List.of(
                new RoutePointDTO(ngo.getLatitude(), ngo.getLongitude()),
                new RoutePointDTO(stop.latitude(), stop.longitude()),
                new RoutePointDTO(ngo.getLatitude(), ngo.getLongitude())
        ));
        segment.setPath(route.path());
        segment.setTotalDistanceKm(roundToOneDecimal(route.distanceMeters() / 1000d));
        segment.setTotalDurationMinutes(roundToOneDecimal(route.durationSeconds() / 60d));

        plan.getRoutes().add(segment);
        plan.setStopCount(1);
        plan.setRouteCount(1);
        plan.setTotalDistanceKm(segment.getTotalDistanceKm());
        plan.setTotalDurationMinutes(segment.getTotalDurationMinutes());
        return plan;
    }

    private OptimizedRouteStopDTO toStopDto(RouteStopCandidate stop, int sequence) {
        OptimizedRouteStopDTO dto = new OptimizedRouteStopDTO();
        dto.setSequence(sequence);
        dto.setLogisticsId(stop.logisticsId());
        dto.setDonationId(stop.donationId());
        dto.setDonationTitle(stop.donationTitle());
        dto.setDonorUsername(stop.donorUsername());
        dto.setAddressLine(stop.addressLine());
        dto.setLatitude(stop.latitude());
        dto.setLongitude(stop.longitude());
        dto.setAvailabilityStart(stop.availabilityStart());
        dto.setAvailabilityEnd(stop.availabilityEnd());
        dto.setTimePreference(stop.timePreference());
        dto.setDayPreference(stop.dayPreference());
        return dto;
    }

    private boolean matchesSchedule(Logistics logistics, LocalDateTime from, LocalDateTime to, String timePreference, String dayPreference) {
        String logisticsTimePreference = normalizeTimePreference(logistics.getTimePreference());
        String logisticsDayPreference = normalizeDayPreference(logistics.getDayPreference());

        if (!"ANYTIME".equals(timePreference)
                && !"ANYTIME".equals(logisticsTimePreference)
                && !logisticsTimePreference.equals(timePreference)) {
            return false;
        }

        if (!"ANY_DAY".equals(dayPreference)
                && !"ANY_DAY".equals(logisticsDayPreference)
                && !logisticsDayPreference.equals(dayPreference)) {
            return false;
        }

        if (from == null && to == null) {
            return true;
        }

        LocalDateTime windowStart = logistics.getAvailabilityStart() != null ? logistics.getAvailabilityStart() : logistics.getPickupdate();
        LocalDateTime windowEnd = logistics.getAvailabilityEnd() != null ? logistics.getAvailabilityEnd() : logistics.getPickupdate();

        if (windowStart == null && windowEnd == null) {
            return false;
        }
        if (windowStart == null) {
            windowStart = windowEnd;
        }
        if (windowEnd == null) {
            windowEnd = windowStart;
        }

        if (from != null && windowEnd.isBefore(from)) {
            return false;
        }
        if (to != null && windowStart.isAfter(to)) {
            return false;
        }
        return true;
    }

    private String normalizeTimePreference(String value) {
        if (value == null || value.isBlank()) {
            return "ANYTIME";
        }
        return value.trim().toUpperCase();
    }

    private String normalizeDayPreference(String value) {
        if (value == null || value.isBlank()) {
            return "ANY_DAY";
        }
        return value.trim().toUpperCase();
    }

    private record RouteStopCandidate(
            Long logisticsId,
            Long donationId,
            String donationTitle,
            String donorUsername,
            String addressLine,
            Double latitude,
            Double longitude,
            LocalDateTime availabilityStart,
            LocalDateTime availabilityEnd,
            String timePreference,
            String dayPreference
    ) {}
}
