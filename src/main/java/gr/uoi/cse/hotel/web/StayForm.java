package gr.uoi.cse.hotel.web;

import gr.uoi.cse.hotel.model.Booking;
import gr.uoi.cse.hotel.model.Extras;
import gr.uoi.cse.hotel.model.Stay;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class StayForm {
	private Long roomId;
	@DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
	private LocalDate checkIn;
	@DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
	private LocalDate checkOut;
	private Integer adults;
	private Integer children;
	private Boolean breakfast;
	private Boolean parking;
	private Boolean airportTransfer;
	private String promoCode;
	private String specialRequests;
	private String actor;

	public Long getRoomId() {
		return roomId;
	}

	public void setRoomId(Long roomId) {
		this.roomId = roomId;
	}

	public LocalDate getCheckIn() {
		return checkIn;
	}

	public void setCheckIn(LocalDate checkIn) {
		this.checkIn = checkIn;
	}

	public LocalDate getCheckOut() {
		return checkOut;
	}

	public void setCheckOut(LocalDate checkOut) {
		this.checkOut = checkOut;
	}

	public Integer getAdults() {
		return adults;
	}

	public void setAdults(Integer adults) {
		this.adults = adults;
	}

	public Integer getChildren() {
		return children;
	}

	public void setChildren(Integer children) {
		this.children = children;
	}

	public Boolean getBreakfast() {
		return breakfast;
	}

	public void setBreakfast(Boolean breakfast) {
		this.breakfast = breakfast;
	}

	public Boolean getParking() {
		return parking;
	}

	public void setParking(Boolean parking) {
		this.parking = parking;
	}

	public Boolean getAirportTransfer() {
		return airportTransfer;
	}

	public void setAirportTransfer(Boolean airportTransfer) {
		this.airportTransfer = airportTransfer;
	}

	public String getPromoCode() {
		return promoCode;
	}

	public void setPromoCode(String promoCode) {
		this.promoCode = promoCode;
	}

	public String getSpecialRequests() {
		return specialRequests;
	}

	public void setSpecialRequests(String specialRequests) {
		this.specialRequests = specialRequests;
	}

	public String getActor() {
		return actor;
	}

	public void setActor(String actor) {
		this.actor = actor;
	}

	Stay stay(boolean transfer) {
		Extras extras = new Extras(Boolean.TRUE.equals(breakfast), Boolean.TRUE.equals(parking), transfer);
		return new Stay(roomId, checkIn, checkOut, adults == null ? 1 : adults,
				children == null ? 0 : children, extras, promoCode);
	}

	Booking booking(String source) {
		if (roomId == null || checkIn == null || checkOut == null || adults == null)
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Room, dates and adults are required");

		return new Booking(stay(Boolean.TRUE.equals(airportTransfer)), specialRequests, source,
				actor == null || actor.isEmpty() ? "reception" : actor);
	}
}
