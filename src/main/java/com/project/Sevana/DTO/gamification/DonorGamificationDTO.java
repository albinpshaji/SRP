package com.project.Sevana.DTO.gamification;

import java.time.LocalDate;
import java.util.List;

import lombok.Data;

@Data
public class DonorGamificationDTO {
	private Long donorId;
	private String username;
	private int impactScore;
	private int totalConfirmedDonations;
	private int deliveredDonations;
	private int currentStreak;
	private int longestStreak;
	private LocalDate lastContributionDate;
	private int badgesUnlocked;
	private String streakUnit;
	private List<BadgeDTO> badges;
}
