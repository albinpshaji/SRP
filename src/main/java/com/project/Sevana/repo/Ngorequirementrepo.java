package com.project.Sevana.repo;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.project.Sevana.model.Requirements;


@Repository
public interface Ngorequirementrepo extends JpaRepository<Requirements,Long>{
	
	@Query(value = "SELECT * FROM requirements WHERE user_id = ?1", nativeQuery = true)
	List<Requirements> findByUser_Userid(Long userid);

	@Query("""
			select r from Requirements r
			join fetch r.user u
			where r.isActive = true
			and (r.fulfilledQuantity is null or r.fulfilledQuantity < r.quantity)
			and (:ngoId is null or u.userid = :ngoId)
			""")
	List<Requirements> findActiveOpenRequirements(@Param("ngoId") Long ngoId);
}
