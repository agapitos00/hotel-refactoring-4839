package gr.uoi.cse.hotel.web;

import gr.uoi.cse.hotel.model.Booking;
import gr.uoi.cse.hotel.model.Extras;
import gr.uoi.cse.hotel.model.Stay;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public record StayForm(Long roomId,
		@DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkIn,
		@DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkOut,
		Integer adults, Integer children, Boolean breakfast, Boolean parking, Boolean airportTransfer,
		String promoCode, String specialRequests, String actor) {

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
