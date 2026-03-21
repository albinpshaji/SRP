package com.project.Sevana.config.controller.donation;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.project.Sevana.DTO.donation.DonationDTO;
import com.project.Sevana.model.Donations;
import com.project.Sevana.model.Users;
import com.project.Sevana.service.donation.Donationservice;

@RestController
public class Donationcontroller {
	private final Donationservice service;
	@Autowired
	public Donationcontroller(Donationservice service) {
		this.service=service;
	}
	
	@GetMapping("/allngos")
	@PreAuthorize("hasAnyAuthority('ADMIN')")
	public List<Users> showallngos(){
		return service.showallngos("NGO","NV_NGO");
	}
	
	@GetMapping("/verngos")
	@PreAuthorize("hasAnyAuthority('ADMIN')")
	public List<Users> showaverifiedngos(){
		return service.showverifiedngos("NGO");
	}
	
	@GetMapping("/ngos")
	@PreAuthorize("hasAnyAuthority('ADMIN','DONOR')")
	public ResponseEntity<Map<String,Object>> showngos(@RequestParam(required = false) String keyword,
													   @RequestParam(defaultValue="0") Long lastid,
													   @RequestParam(defaultValue="2") int size,
													   @RequestParam(required = false) Double userLat,
													   @RequestParam(required = false) Double userLon){
		
		Map<String,Object> response = service.showngos(keyword,lastid,size,userLat,userLon);
		return ResponseEntity.ok(response);
	}
	
	@PostMapping("/ngos/donate")
	@PreAuthorize("hasAuthority('DONOR')")
	public ResponseEntity<?> givedirectdonation(@RequestPart DonationDTO data,@RequestPart MultipartFile imagefile) {
		try {
			String don = service.givedirectdonation(data,imagefile);
			return new ResponseEntity<>(don,HttpStatus.CREATED);
		}
		catch(Exception e) {
			return new ResponseEntity<>(e.getMessage(),HttpStatus.INTERNAL_SERVER_ERROR);
		}
		
	}
	
	@GetMapping("/getmarketplaceitems")
	@PreAuthorize("hasAuthority('NGO')")
	public ResponseEntity<List<Donations>> getmarketplaceitems(){
		List<Donations> donations = service.getmarketplacedonations();
		return ResponseEntity.ok(donations);
	}
	
	
	@GetMapping("/mydonations")
	@PreAuthorize("hasAuthority('DONOR')")
	public List<Donations> getmydonations(){
		return service.getmydonations();
	}
	
	@GetMapping("/mydonations/{donid}")
	@PreAuthorize("hasAnyAuthority('DONOR','NGO')")
	public ResponseEntity<byte[]> getimagebyprodid(@PathVariable long donid){
		Donations don = service.getdonationbyid(donid);
		byte[] image = don.getImagedata();
		if(image ==null) {
			return ResponseEntity.notFound().build();
		}
		return ResponseEntity.ok().contentType(MediaType.valueOf(don.getImagetype()))
				.body(image);
	}
	
	@GetMapping("/incomingdonations")
	@PreAuthorize("hasAuthority('NGO')")
	public List<Donations> getincomingdonations(){
		return service.getincomingdonations();
	}

	@GetMapping("/incomingdonations/{id}")
	@PreAuthorize("hasAuthority('NGO')")
	public ResponseEntity<Donations> getincomingdonationbyid(@PathVariable Long id){
		Donations don = service.getdonationbyid(id);
		if(don != null) {
			return ResponseEntity.ok(don);
		}
		return ResponseEntity.notFound().build();
	}
	
	
	@PutMapping("/incomingdonations/{id}")
	@PreAuthorize("hasAuthority('NGO')")
	public String acceptdonations(@PathVariable Long id,@RequestBody DonationDTO datastatus) {
		String status = datastatus.getStatus();
		return service.acceptdonations(id,status);
	}
	
	@PutMapping("/ngos/marketplace/claim/{donid}")
	@PreAuthorize("hasAuthority('NGO')")
	public ResponseEntity<String> claimItem(@PathVariable Long donid){
		String sta = service.claimItem(donid);
		return ResponseEntity.ok("item claimed successfully");
	}
	
	@DeleteMapping("/mydonations/{donid}")
	@PreAuthorize("hasAuthority('DONOR')")
	public ResponseEntity<String> deletedonation(@PathVariable Long donid) {
		try {
			String response = service.deletedonation(donid);
			if ("success".equals(response)) {
				return ResponseEntity.ok("Donation deleted successfully");
			} else {
				return ResponseEntity.badRequest().body(response);
			}
		} catch (Exception e) {
			return ResponseEntity.internalServerError().body("Error: " + e.getMessage());
		}
	}
	
}
