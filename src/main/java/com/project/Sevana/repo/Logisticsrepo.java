package com.project.Sevana.repo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import jakarta.transaction.Transactional;

import com.project.Sevana.model.Logistics;

@Repository
public interface Logisticsrepo extends JpaRepository<Logistics, Long> {

	@Query("""
			select l from Logistics l
			join l.donation d
			join d.recipient r
			where r.username = :username
			order by coalesce(l.availabilityStart, l.pickupdate, l.createdAt), l.createdAt
			""")
	List<Logistics> findByDonationRecipientUsername(@Param("username") String username);

	@Modifying
	@Transactional
	@Query(value = "UPDATE logistics SET deliverystatus = :status, updated_at = NOW() WHERE donationid = :donId", nativeQuery = true)
	int updateDeliveryStatusByDonationId(@Param("donId") Long donId, @Param("status") String status);
}
