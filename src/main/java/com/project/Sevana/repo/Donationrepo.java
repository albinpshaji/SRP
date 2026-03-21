package com.project.Sevana.repo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.project.Sevana.model.Donations;

import jakarta.transaction.Transactional;
@Repository
public interface Donationrepo extends JpaRepository<Donations,Long>{
	List<Donations> findByDonorUserid(Long userid);

	@Query("""
			select d from Donations d
			left join fetch d.logistics
			where d.donor.userid = :donorId and upper(d.status) = 'ACCEPTED'
			order by d.createdAt asc
			""")
	List<Donations> findConfirmedByDonorUserid(@Param("donorId") Long donorId);

	@Query("""
			select d from Donations d
			join fetch d.donor donor
			left join fetch d.logistics
			where upper(d.status) = 'ACCEPTED'
			order by donor.userid asc, d.createdAt asc
			""")
	List<Donations> findAllConfirmedWithDonor();
	
	List<Donations> findByRecipientUsername(String username);
	
	@Modifying
	@Transactional
	@Query(value="update donations set status=:status where donationid=:id",nativeQuery=true)
	int updatestatus(@Param("id")Long id,@Param("status")String status);
	
	@Query(value="select * from donations where donationid= :id and recipient_id= :nid",nativeQuery=true)
	Donations getCorrectNgo(@Param("id")Long id,@Param("nid")Long nid);

	@Query(value="select * from donations where recipient_id is null",nativeQuery=true)
	List<Donations> findformarketplace();
	
	@Modifying
	@Transactional
	@Query(value="update donations set recipient_id=:rid, status= 'ACCEPTED' where donationid=:id",nativeQuery=true)
	int claimitem(Long id, Long rid);
}
