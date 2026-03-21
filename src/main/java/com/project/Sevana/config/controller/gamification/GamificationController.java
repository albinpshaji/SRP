package com.project.Sevana.config.controller.gamification;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.project.Sevana.DTO.gamification.DonorGamificationDTO;
import com.project.Sevana.DTO.gamification.LeaderboardEntryDTO;
import com.project.Sevana.service.gamification.GamificationService;

@RestController
public class GamificationController {
	private final GamificationService gamificationService;

	@Autowired
	public GamificationController(GamificationService gamificationService) {
		this.gamificationService = gamificationService;
	}

	@GetMapping("/gamification/me")
	@PreAuthorize("hasAuthority('DONOR')")
	public ResponseEntity<DonorGamificationDTO> getMyStats() {
		return ResponseEntity.ok(gamificationService.getAuthenticatedDonorStats());
	}

	@GetMapping("/gamification/leaderboard")
	@PreAuthorize("hasAnyAuthority('DONOR','NGO','ADMIN')")
	public ResponseEntity<List<LeaderboardEntryDTO>> getLeaderboard(@RequestParam(defaultValue = "10") int limit) {
		return ResponseEntity.ok(gamificationService.getLeaderboard(limit));
	}
}
