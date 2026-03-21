package com.project.Sevana.DTO.gamification;

import java.time.LocalDate;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class BadgeDTO {
	private String key;
	private String name;
	private String description;
	private boolean unlocked;
	private LocalDate awardedAt;
}
