package com.project.Sevana.repo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.project.Sevana.model.Ngos;

import jakarta.transaction.Transactional;

@Repository
public interface Ngosrepo extends JpaRepository<Ngos,Long>{
	Ngos findByUserUserid(Long userid);

	@Query("SELECT new com.project.Sevana.model.Ngos(n.userid, n.licenceno, n.website) FROM Ngos n WHERE n.userid = :userid")
	Ngos findProfileMetaByUserid(@Param("userid") Long userid);

	@Modifying
	@Transactional
	@Query("update Ngos n set n.licenceno = :licenceno, n.website = :website where n.userid = :userid")
	int updateProfileMeta(@Param("userid") Long userid, @Param("licenceno") String licenceno, @Param("website") String website);
}
