package com.project.Sevana.service.donation;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.project.Sevana.DTO.donation.DonationDTO;
import com.project.Sevana.model.Donations;
import com.project.Sevana.model.Logistics;
import com.project.Sevana.model.Requirements;
import com.project.Sevana.model.Users;
import com.project.Sevana.repo.Donationrepo;
import com.project.Sevana.repo.Logisticsrepo;
import com.project.Sevana.repo.Ngorequirementrepo;
import com.project.Sevana.repo.Userrepo;
import com.project.Sevana.service.logistics.GeocodingService;

@Service
public class Donationservice {
	private final Donationrepo donrepo;
	private final Userrepo userrepo;
	private final Logisticsrepo logisticsrepo;
	private final Ngorequirementrepo ngorequirementrepo;
	private final GeocodingService geocodingService;
	private final GeometryFactory geometryFactory = new GeometryFactory();
	
	@Autowired
	public Donationservice(Donationrepo donrepo,Userrepo userrepo,Logisticsrepo logisticsrepo,Ngorequirementrepo ngorequirementrepo, GeocodingService geocodingService){
		this.donrepo=donrepo;
		this.userrepo=userrepo;
		this.logisticsrepo=logisticsrepo;
		this.ngorequirementrepo=ngorequirementrepo;
		this.geocodingService = geocodingService;
	}
	
	//to get the authenticateduser from jwtitself(stored in memory) used so that a user cant impersonate as an another person
	public Users getAuthenticatedUser() {
		String username= SecurityContextHolder.getContext().getAuthentication().getName();
		return userrepo.findByUsername(username);
	}
	
	@Transactional
	public String givedirectdonation(DonationDTO data,MultipartFile imagefile) throws IOException {
		Users donor = getAuthenticatedUser();
		
		if(data.getRecepientid()==null) {//this is for the market place
			Donations donation = new Donations();
			donation.setTitle(data.getTitle());
			donation.setCategory(data.getCategory());
			donation.setDescription(data.getDescription());
			donation.setStatus("PENDING");
			donation.setImagetype(imagefile.getContentType());
			donation.setImagename(imagefile.getOriginalFilename());
			donation.setImagedata(imagefile.getBytes());
			donation.setDonor(donor);
			donation.setRecipient(null);
			
			
			Donations savedDonation = donrepo.save(donation);
			
			
			if (data.getLogistics() != null) {
				Logistics logistics = buildLogistics(data, savedDonation);
				logisticsrepo.save(logistics); 
			}
			return "success";
		}
		
		Users recepient = null;
		Requirements targetRequirement = null;
		
		if (data.getRequirementid() != null) {
			//fulfilling a specific NGO requirement
			targetRequirement = ngorequirementrepo.findById(data.getRequirementid()).orElse(null);
			if (targetRequirement == null) {
				return "Error: requirement not found";
			}
			recepient = targetRequirement.getUser();
		} else {
			//direct donation to NGO without specific requirement
			recepient = userrepo.findById(data.getRecepientid()).orElse(null);
		}
		
		if(donor==null)
			return "Error:you are not logged in properly";
		if(recepient==null)
			return "Error:ngo selected not exists";
		if(!recepient.getRole().equals("NGO"))
			return "This is not a ngo";
			
		Donations donation = new Donations();
		donation.setTitle(data.getTitle());
		donation.setCategory(data.getCategory());
		donation.setDescription(data.getDescription());
		donation.setStatus("PENDING");
		donation.setImagetype(imagefile.getContentType());
		donation.setImagename(imagefile.getOriginalFilename());
		donation.setImagedata(imagefile.getBytes());
		donation.setDonor(donor);
		donation.setRecipient(recepient);
		
		if (targetRequirement != null) {
			donation.setRequirement(targetRequirement);
			donation.setQuantityProvided(data.getQuantityProvided());
		}
		
		
		Donations savedDonation = donrepo.save(donation);
		
		
		if (data.getLogistics() != null) {
			Logistics logistics = buildLogistics(data, savedDonation);
			logisticsrepo.save(logistics); 
		}
		
		return "success";
	}

	private Logistics buildLogistics(DonationDTO data, Donations donation) {
		Logistics logistics = new Logistics();
		logistics.setMethod(data.getLogistics().getMethod());
		logistics.setPickupdate(data.getLogistics().getPickupdate());
		logistics.setAvailabilityStart(data.getLogistics().getAvailabilityStart());
		logistics.setAvailabilityEnd(data.getLogistics().getAvailabilityEnd());
		logistics.setTimePreference(normalizeTimePreference(data.getLogistics().getTimePreference()));
		logistics.setDayPreference(normalizeDayPreference(data.getLogistics().getDayPreference()));
		logistics.setDeliverystatus("PENDING");
		logistics.setDonation(donation);

		if (logistics.getAvailabilityStart() != null && logistics.getAvailabilityEnd() != null
				&& logistics.getAvailabilityEnd().isBefore(logistics.getAvailabilityStart())) {
			throw new IllegalArgumentException("Availability end must be after availability start");
		}

		if ("Pickup".equalsIgnoreCase(data.getLogistics().getMethod())) {
			Double pickupLatitude = data.getLogistics().getPickupLatitude();
			Double pickupLongitude = data.getLogistics().getPickupLongitude();
			if (pickupLatitude == null || pickupLongitude == null) {
				throw new IllegalArgumentException("Pickup coordinates are required for pickup logistics");
			}
			logistics.setPickupPoint(createPoint(pickupLatitude, pickupLongitude));
			String addressLine = data.getLogistics().getAddress_line();
			if (addressLine == null || addressLine.isBlank()) {
				addressLine = geocodingService.reverseGeocode(pickupLatitude, pickupLongitude);
			}
			logistics.setAddressLine(addressLine);
		} else {
			logistics.setAddressLine(data.getLogistics().getAddress_line());
			logistics.setPickupPoint(null);
		}

		return logistics;
	}

	private Point createPoint(Double latitude, Double longitude) {
		Point point = geometryFactory.createPoint(new Coordinate(longitude, latitude));
		point.setSRID(4326);
		return point;
	}

	private String normalizeTimePreference(String value) {
		if (value == null || value.isBlank()) {
			return "ANYTIME";
		}
		return value.trim().toUpperCase();
	}

	private String normalizeDayPreference(String value) {
		if (value == null || value.isBlank()) {
			return "ANY_DAY";
		}
		return value.trim().toUpperCase();
	}

	public List<Users> showallngos(String role1,String role2) {
		return userrepo.findByRoles(role1,role2);
	}
	
	@Transactional(readOnly = true)// here there is a cursor pagination
	public Map<String,Object> showngos(String keyword, Long lastid, int size, Double userLat, Double userLon) {
		Map<String,Object> res = new HashMap<>();
		List<Users> ngos;
		
		if (userLat != null && userLon != null) {
		    // For distance sorting, lastid isn't strictly an offset by id. We'll interpret it as a rough literal offset 
		    int offset = lastid.intValue();
		    ngos = userrepo.findNearbyNgos(keyword, userLat, userLon, size, offset);
		    // Recalculate discrete distance metrics for formatted output
		    for (Users ngo : ngos) {
		        if (ngo.getLatitude() != null && ngo.getLongitude() != null) {
		            double R = 6371; // Radius of the earth in km
		            double dLat = Math.toRadians(ngo.getLatitude() - userLat);
		            double dLon = Math.toRadians(ngo.getLongitude() - userLon);
		            double a = Math.sin(dLat / 2) * Math.sin(dLat / 2) + 
		                       Math.cos(Math.toRadians(userLat)) * Math.cos(Math.toRadians(ngo.getLatitude())) * 
		                       Math.sin(dLon / 2) * Math.sin(dLon / 2);
		            double distanceResult = R * (2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a)));
		            ngo.setDistance(distanceResult);
		        }
		    }
		} else {
		    ngos = userrepo.searchbyanything(keyword, lastid, size);
		}
		
		Long nextCursor = null;
		if(!ngos.isEmpty()) {
		    if (userLat != null && userLon != null) {
		        nextCursor = lastid + size; // when sorting by distance, increment page offset
		    } else {
			    nextCursor = ngos.get(ngos.size()-1).getUserid();
		    }
		}
		
		res.put("nextCursor", nextCursor);
		res.put("content", ngos);
		res.put("hasMore", ngos.size()==size);
		
		return res;
	}
	
	@Transactional(readOnly = true)
	public List<Donations> getmydonations() {
		Long uid = getAuthenticatedUser().getUserid();
		return donrepo.findByDonorUserid(uid);
	}
	
	@Transactional(readOnly = true)
	public List<Donations> getincomingdonations() {
		String username = getAuthenticatedUser().getUsername();
		return donrepo.findByRecipientUsername(username);
	}
	
	@Transactional
	public String acceptdonations(Long id,String status) {
		Long nid = getAuthenticatedUser().getUserid();
		Donations dono = donrepo.getCorrectNgo(id,nid);
		
		if(dono==null) {
			return"retry";
		}
		
		try {
			String oldStatus = dono.getStatus();
			//prevent double donation when some rejects and accepts donation again
			if (oldStatus != null && oldStatus.equalsIgnoreCase(status)) {
				return "success";
			}

			donrepo.updatestatus(id,status);
			
			if ("accepted".equalsIgnoreCase(status)) {
				logisticsrepo.updateDeliveryStatusByDonationId(id, "ACCEPTED");
				
				//handles requirement fulfillment(adding quantitydsgdf)
				if (dono.getRequirement() != null) {
					Requirements req = dono.getRequirement();
					int currentFulfilled = req.getFulfilledQuantity() != null ? req.getFulfilledQuantity() : 0;
					int provided = dono.getQuantityProvided() != null ? dono.getQuantityProvided() : 0;
					
					req.setFulfilledQuantity(currentFulfilled + provided);
					
					if (req.getFulfilledQuantity() >= req.getQuantity()) {
						req.setIsActive(false);
					}
					
					ngorequirementrepo.save(req);
				}
			} else if ("rejected".equalsIgnoreCase(status) || "cancelled".equalsIgnoreCase(status)) {
				//reverts requirement fulfillment if it was previously accepted
				if ("accepted".equalsIgnoreCase(oldStatus) && dono.getRequirement() != null) {
					Requirements req = dono.getRequirement();
					int currentFulfilled = req.getFulfilledQuantity() != null ? req.getFulfilledQuantity() : 0;
					int provided = dono.getQuantityProvided() != null ? dono.getQuantityProvided() : 0;
					
					int newFulfilled = currentFulfilled - provided;
					if (newFulfilled < 0) newFulfilled = 0;
					
					req.setFulfilledQuantity(newFulfilled);
					
					if (req.getFulfilledQuantity() < req.getQuantity()) {
						req.setIsActive(true);
					}
					
					ngorequirementrepo.save(req);
				}
			}
			
			return "success";
		}
		catch(Exception e) {
			return "failure"+e;
		}
	}
	
	@Transactional(readOnly = true)
	public Donations getdonationbyid(long donid) {
		
		Donations don = donrepo.findById(donid).orElse(null);
		
		if(don!=null)
			return don;
		
		return null;
		
	}
	
	@Transactional(readOnly=true)
	public List<Donations> getmarketplacedonations() {
		return donrepo.findformarketplace(); 
	}

	@Transactional
	public String claimItem(Long id) {
		Long rid = getAuthenticatedUser().getUserid();
		donrepo.claimitem(id,rid);
		logisticsrepo.updateDeliveryStatusByDonationId(id, "ACCEPTED");
		return "donation claiming has been done";
	}

	public List<Users> showverifiedngos(String string) {
		return userrepo.findByRole(string);
	}

	@Transactional
	public String deletedonation(Long donid) {
		Long uid = getAuthenticatedUser().getUserid();
		Donations don = donrepo.findById(donid).orElse(null);
		
		if (don == null) {
			return "Error: Donation not found";
		}
		
		if (don.getDonor() == null || !don.getDonor().getUserid().equals(uid)) {
			return "Error: Unauthorized to delete this donation";
		}
		
		//prevents deletion if in transit or delivered
		if (don.getLogistics() != null) {
			String deliverystatus = don.getLogistics().getDeliverystatus();
			if ("IN_TRANSIT".equalsIgnoreCase(deliverystatus) || "DELIVERED".equalsIgnoreCase(deliverystatus)) {
				return "Error: Cannot delete a donation that is already in transit or delivered";
			}
		}
		
		//if accepted revert requirement fulfillment
		if ("ACCEPTED".equalsIgnoreCase(don.getStatus()) && don.getRequirement() != null) {
			Requirements req = don.getRequirement();
			int currentFulfilled = req.getFulfilledQuantity() != null ? req.getFulfilledQuantity() : 0;
			int provided = don.getQuantityProvided() != null ? don.getQuantityProvided() : 0;
			
			int newFulfilled = currentFulfilled - provided;
			if (newFulfilled < 0) newFulfilled = 0;
			
			req.setFulfilledQuantity(newFulfilled);
			
			if (req.getFulfilledQuantity() < req.getQuantity()) {
				req.setIsActive(true);
			}
			
			ngorequirementrepo.save(req);
		}
		
		if (don.getLogistics() != null) {
			logisticsrepo.delete(don.getLogistics());
		}
		
		donrepo.delete(don);
		
		return "success";
	}
	
}
