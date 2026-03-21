package com.project.Sevana.DTO.gamification;

import lombok.Data;

@Data
public class LeaderboardEntryDTO {
	private int rank;
	private Long donorId;
	private String username;
	private int impactScore;
	private int totalConfirmedDonations;
	private int deliveredDonations;
	private int currentStreak;
	private int longestStreak;
	private int badgesUnlocked;
}
