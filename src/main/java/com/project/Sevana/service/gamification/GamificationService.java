package com.project.Sevana.service.gamification;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.project.Sevana.DTO.gamification.BadgeDTO;
import com.project.Sevana.DTO.gamification.DonorGamificationDTO;
import com.project.Sevana.DTO.gamification.LeaderboardEntryDTO;
import com.project.Sevana.model.Donations;
import com.project.Sevana.model.Users;
import com.project.Sevana.repo.Donationrepo;
import com.project.Sevana.repo.Userrepo;

@Service
@Transactional(readOnly = true)
public class GamificationService {
	private static final String STREAK_UNIT = "MONTHS";

	private final Donationrepo donationrepo;
	private final Userrepo userrepo;

	@Autowired
	public GamificationService(Donationrepo donationrepo, Userrepo userrepo) {
		this.donationrepo = donationrepo;
		this.userrepo = userrepo;
	}

	public DonorGamificationDTO getAuthenticatedDonorStats() {
		Users donor = getAuthenticatedUser();
		List<Donations> confirmedDonations = donationrepo.findConfirmedByDonorUserid(donor.getUserid());
		return buildDonorStats(donor, confirmedDonations);
	}

	public List<LeaderboardEntryDTO> getLeaderboard(int limit) {
		List<Donations> confirmedDonations = donationrepo.findAllConfirmedWithDonor();
		Map<Long, List<Donations>> donationsByDonor = confirmedDonations.stream()
				.filter(donation -> donation.getDonor() != null)
				.collect(Collectors.groupingBy(donation -> donation.getDonor().getUserid()));

		List<DonorGamificationDTO> donorStats = new ArrayList<>();
		for (Map.Entry<Long, List<Donations>> entry : donationsByDonor.entrySet()) {
			Optional<Users> donor = userrepo.findById(entry.getKey());
			if (donor.isEmpty()) {
				continue;
			}
			donorStats.add(buildDonorStats(donor.get(), entry.getValue()));
		}

		List<DonorGamificationDTO> rankedDonors = donorStats.stream()
				.sorted(Comparator.comparingInt(DonorGamificationDTO::getImpactScore).reversed()
						.thenComparing(Comparator.comparingInt(DonorGamificationDTO::getDeliveredDonations).reversed())
						.thenComparing(Comparator.comparingInt(DonorGamificationDTO::getTotalConfirmedDonations).reversed())
						.thenComparing(DonorGamificationDTO::getUsername, String.CASE_INSENSITIVE_ORDER))
				.limit(Math.max(limit, 1))
				.toList();

		List<LeaderboardEntryDTO> leaderboard = new ArrayList<>();
		for (int i = 0; i < rankedDonors.size(); i++) {
			DonorGamificationDTO donor = rankedDonors.get(i);
			LeaderboardEntryDTO entry = new LeaderboardEntryDTO();
			entry.setRank(i + 1);
			entry.setDonorId(donor.getDonorId());
			entry.setUsername(donor.getUsername());
			entry.setImpactScore(donor.getImpactScore());
			entry.setTotalConfirmedDonations(donor.getTotalConfirmedDonations());
			entry.setDeliveredDonations(donor.getDeliveredDonations());
			entry.setCurrentStreak(donor.getCurrentStreak());
			entry.setLongestStreak(donor.getLongestStreak());
			entry.setBadgesUnlocked(donor.getBadgesUnlocked());
			leaderboard.add(entry);
		}

		return leaderboard;
	}

	private DonorGamificationDTO buildDonorStats(Users donor, List<Donations> confirmedDonations) {
		List<Donations> sortedDonations = confirmedDonations.stream()
				.sorted(Comparator.comparing(Donations::getCreatedAt))
				.toList();

		int totalConfirmedDonations = sortedDonations.size();
		int deliveredDonations = (int) sortedDonations.stream()
				.filter(donation -> donation.getLogistics() != null
						&& "DELIVERED".equalsIgnoreCase(donation.getLogistics().getDeliverystatus()))
				.count();

		StreakStats streakStats = calculateMonthStreaks(sortedDonations);
		List<BadgeDTO> badges = buildBadges(sortedDonations, streakStats);
		int impactScore = (totalConfirmedDonations * 100) + (deliveredDonations * 40) + (streakStats.currentStreak() * 25);

		DonorGamificationDTO dto = new DonorGamificationDTO();
		dto.setDonorId(donor.getUserid());
		dto.setUsername(donor.getUsername());
		dto.setImpactScore(impactScore);
		dto.setTotalConfirmedDonations(totalConfirmedDonations);
		dto.setDeliveredDonations(deliveredDonations);
		dto.setCurrentStreak(streakStats.currentStreak());
		dto.setLongestStreak(streakStats.longestStreak());
		dto.setLastContributionDate(sortedDonations.isEmpty() ? null : sortedDonations.get(sortedDonations.size() - 1).getCreatedAt().toLocalDate());
		dto.setBadgesUnlocked((int) badges.stream().filter(BadgeDTO::isUnlocked).count());
		dto.setStreakUnit(STREAK_UNIT);
		dto.setBadges(badges);
		return dto;
	}

	private List<BadgeDTO> buildBadges(List<Donations> sortedDonations, StreakStats streakStats) {
		List<BadgeDTO> badges = new ArrayList<>();
		badges.add(new BadgeDTO(
				"FIRST_DONATION",
				"First Donation",
				"Unlocked after your first confirmed contribution.",
				sortedDonations.size() >= 1,
				getDonationDateAtPosition(sortedDonations, 1)));
		badges.add(new BadgeDTO(
				"HELPING_HAND",
				"Helping Hand",
				"Unlocked after 5 confirmed donations.",
				sortedDonations.size() >= 5,
				getDonationDateAtPosition(sortedDonations, 5)));
		badges.add(new BadgeDTO(
				"STREAK_KEEPER",
				"Streak Keeper",
				"Unlocked by donating across 3 consecutive months.",
				streakStats.longestStreak() >= 3,
				streakStats.firstThreeMonthStreakDate()));
		badges.add(new BadgeDTO(
				"COMMUNITY_HERO",
				"Community Hero",
				"Unlocked after 10 confirmed donations.",
				sortedDonations.size() >= 10,
				getDonationDateAtPosition(sortedDonations, 10)));
		return badges;
	}

	private LocalDate getDonationDateAtPosition(List<Donations> sortedDonations, int position) {
		if (sortedDonations.size() < position) {
			return null;
		}
		return sortedDonations.get(position - 1).getCreatedAt().toLocalDate();
	}

	private StreakStats calculateMonthStreaks(List<Donations> sortedDonations) {
		List<YearMonth> activeMonths = sortedDonations.stream()
				.map(Donations::getCreatedAt)
				.map(YearMonth::from)
				.collect(Collectors.collectingAndThen(Collectors.toCollection(LinkedHashSet::new), ArrayList::new));

		if (activeMonths.isEmpty()) {
			return new StreakStats(0, 0, null);
		}

		int longestStreak = 1;
		int runningStreak = 1;
		LocalDate firstThreeMonthStreakDate = null;

		for (int i = 1; i < activeMonths.size(); i++) {
			if (activeMonths.get(i - 1).plusMonths(1).equals(activeMonths.get(i))) {
				runningStreak++;
			} else {
				runningStreak = 1;
			}

			if (runningStreak > longestStreak) {
				longestStreak = runningStreak;
			}

			if (runningStreak >= 3 && firstThreeMonthStreakDate == null) {
				firstThreeMonthStreakDate = activeMonths.get(i).atEndOfMonth();
			}
		}

		int currentStreak = 1;
		for (int i = activeMonths.size() - 1; i > 0; i--) {
			if (activeMonths.get(i - 1).plusMonths(1).equals(activeMonths.get(i))) {
				currentStreak++;
			} else {
				break;
			}
		}

		return new StreakStats(currentStreak, longestStreak, firstThreeMonthStreakDate);
	}

	private Users getAuthenticatedUser() {
		String username = SecurityContextHolder.getContext().getAuthentication().getName();
		return userrepo.findByUsername(username);
	}

	private record StreakStats(int currentStreak, int longestStreak, LocalDate firstThreeMonthStreakDate) {
	}
}
