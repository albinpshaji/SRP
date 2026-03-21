package com.project.Sevana.config.controller.user;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.project.Sevana.DTO.user.LoginresponseDTO;
import com.project.Sevana.DTO.user.UserDTO;
import com.project.Sevana.model.Users;
import com.project.Sevana.service.user.Userservice;

@RestController
public class Usercontroller {
	
	private final Userservice service;
	
	@Autowired
	public Usercontroller(Userservice service) {
		this.service=service;
	}
	
	@GetMapping("/users/{userid}")
	@PreAuthorize("hasAnyAuthority('DONOR','NGO','NV_NGO')")
	public ResponseEntity<UserDTO> getprofiledata(@PathVariable Long userid){
		UserDTO data = service.getprofiledata(userid);
		return ResponseEntity.ok(data);
		
	}

	@GetMapping("/users/profile/me")
	@PreAuthorize("hasAnyAuthority('DONOR','NGO','NV_NGO')")
	public ResponseEntity<UserDTO> getCurrentProfile() {
		UserDTO data = service.getCurrentProfileData();
		return ResponseEntity.ok(data);
	}

	@PutMapping("/users/me")
	@PreAuthorize("hasAnyAuthority('DONOR','NGO','NV_NGO')")
	public ResponseEntity<LoginresponseDTO> updateProfile(
			@RequestPart UserDTO user,
			@RequestPart(required = false) MultipartFile profilepic) throws Exception {
		LoginresponseDTO response = service.updateProfile(user, profilepic);
		return ResponseEntity.ok(response);
	}
	
	@GetMapping("/users")
	@PreAuthorize("hasAuthority('ADMIN')")
	public List<Users> getusers() {
		return service.getusers();
	}
	
	@GetMapping("/user/{usrid}/image")
	@PreAuthorize("hasAnyAuthority('DONOR','NGO','NV_NGO','ADMIN')")
	public ResponseEntity<byte[]> getimagebyuserid(@PathVariable long usrid){
		Users usr = service.getuserbyid(usrid);
		byte[] image = usr.getProfileimagedata();
		if(image ==null) {
			return ResponseEntity.notFound().build();
		}
		return ResponseEntity.ok().contentType(MediaType.valueOf(usr.getProfileimagetype()))
				.body(image);
	}
	
	
}
