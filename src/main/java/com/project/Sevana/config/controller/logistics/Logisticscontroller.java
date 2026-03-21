package com.project.Sevana.config.controller.logistics;

import java.util.List;
import java.time.LocalDateTime;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.project.Sevana.DTO.logistics.LogisticsDTO;
import com.project.Sevana.DTO.logistics.LogisticsRoutePlanDTO;
import com.project.Sevana.DTO.logistics.LogisticsResponseDTO;
import com.project.Sevana.DTO.logistics.OptimizedRouteResponseDTO;
import com.project.Sevana.model.Logistics;
import com.project.Sevana.service.logistics.Logisticsservice;

@RestController
public class Logisticscontroller {

    private final Logisticsservice logisticsservice;

    @Autowired
    public Logisticscontroller(Logisticsservice logisticsservice) {
        this.logisticsservice = logisticsservice;
    }

    
    @GetMapping("/logistics")
    @PreAuthorize("hasAuthority('NGO')")
    public ResponseEntity<List<LogisticsResponseDTO>> getLogisticsForNgo() {
        return ResponseEntity.ok(logisticsservice.getLogisticsForNgo());
    }

    @GetMapping("/logistics/optimized-route")
    @PreAuthorize("hasAuthority('NGO')")
    public ResponseEntity<OptimizedRouteResponseDTO> getOptimizedPickupRoute() {
        return ResponseEntity.ok(logisticsservice.getOptimizedPickupRoute());
    }

    @GetMapping("/logistics/routes")
    @PreAuthorize("hasAuthority('NGO')")
    public ResponseEntity<LogisticsRoutePlanDTO> getRoutePlan(
            @RequestParam(required = false) String mode,
            @RequestParam(required = false) Long logisticsId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(required = false) String timePreference,
            @RequestParam(required = false) String dayPreference) {
        return ResponseEntity.ok(logisticsservice.getRoutePlan(mode, logisticsId, from, to, timePreference, dayPreference));
    }

    @PutMapping("/logistics/{id}")
    @PreAuthorize("hasAuthority('NGO')")
    public ResponseEntity<String> updateDeliveryStatus(@PathVariable Long id, @RequestBody LogisticsDTO dto) {
    	
        String result = logisticsservice.updateDeliveryStatus(id, dto);
        if ("success".equals(result)) {
            return ResponseEntity.ok("Delivery status updated successfully");
        }
        return ResponseEntity.badRequest().body("Logistics record not found");
    }
}
