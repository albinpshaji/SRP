package com.project.Sevana.repo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import jakarta.transaction.Transactional;
import com.project.Sevana.model.Users;

@Repository
public interface Userrepo extends JpaRepository<Users,Long>{

	//there is a new constructor in users which does not accept images so that the login should work
	@Query("SELECT new com.project.Sevana.model.Users(u.userid, u.username, u.password, u.role, u.phone, u.location, u.isverified) FROM Users u WHERE u.username = :username")
	Users findByUsername(String username);
	
	@Query("SELECT new com.project.Sevana.model.Users(u.userid, u.username, u.password, u.role, u.phone, u.location, u.isverified) FROM Users u WHERE u.role = :role")
	List<Users> findByRole(String role);
	
	@Query("SELECT new com.project.Sevana.model.Users(u.userid, u.username, u.password, u.role, u.phone, u.location, u.isverified) " +
		       "FROM Users u WHERE u.role IN (:role1, :role2)")
	List<Users> findByRoles(@Param("role1")String role1,@Param("role2")String role2);
	
	@Modifying
	@Transactional
	@Query(value="update users set isverified =:isverify,role ='NGO' where userid=:id",nativeQuery=true)
	int verifyuser(@Param("id")Long id,@Param("isverify")String isverify);
	
	@Modifying
	@Transactional
	@Query(value="update users set isverified =:isverify,role ='NV_NGO' where userid=:id",nativeQuery=true)
	int rejectuser(@Param("id")Long id,@Param("isverify")String isverify);

	@Query(value = """
			select * from users where(
			lower(username) like lower(concat('%',:keyword,'%')) or
			lower(location) like lower(concat('%',:keyword,'%'))) and role='NGO' and userid>:lastid
			order by userid ASC limit :size
			""", nativeQuery = true)
	List<Users> searchbyanything(@Param("keyword") String keyword,@Param("lastid")Long lastid,@Param("size") int size);
	
	@Query(value = """
		    SELECT *, 
		    (6371 * acos(
		        cos(radians(:userLat)) * cos(radians(ST_Y(location_point))) * cos(radians(ST_X(location_point)) - radians(:userLon)) + 
		        sin(radians(:userLat)) * sin(radians(ST_Y(location_point)))
		    )) AS distance 
		    FROM users 
		    WHERE role = 'NGO' 
		    AND (:keyword IS NULL OR lower(username) LIKE lower(concat('%', :keyword, '%')))
		    ORDER BY distance ASC
		    LIMIT :size OFFSET :offset
		    """, nativeQuery = true)
	List<Users> findNearbyNgos(@Param("keyword") String keyword, 
		                       @Param("userLat") Double userLat, 
		                       @Param("userLon") Double userLon, 
		                       @Param("size") int size,
		                       @Param("offset") int offset);
	
	@Query("SELECT new com.project.Sevana.model.Users(u.userid, u.username, u.password, u.role, u.phone, u.location, u.isverified) FROM Users u WHERE u.email = :email")
	Users findByEmail(@Param("email") String email);

	@Query("SELECT new com.project.Sevana.model.Users(u.userid, u.username, u.password, u.role, u.phone, u.location, u.isverified, u.locationPoint) FROM Users u WHERE u.username = :username")
	Users findProfileByUsername(@Param("username") String username);

	@Query("SELECT new com.project.Sevana.model.Users(u.userid, u.username, u.password, u.role, u.phone, u.location, u.isverified, u.locationPoint) FROM Users u WHERE u.userid = :userid")
	Users findProfileByUserid(@Param("userid") Long userid);
}
