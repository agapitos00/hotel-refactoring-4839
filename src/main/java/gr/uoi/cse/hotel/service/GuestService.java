package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.repository.*;

import java.time.LocalDateTime;
import java.util.*;

class GuestService {
	private final GuestRepository guests;
	private final EventRepository events;
	private final List<String> outbox;

	GuestService(GuestRepository guests, EventRepository events, List<String> outbox) {
		this.guests = guests;
		this.events = events;
		this.outbox = outbox;
	}

	Guest createGuest(String firstName, String lastName, String email, String phone, String country,
			String documentNumber, boolean vip, String actor, boolean sendWelcome) {
		validateGuest(null, firstName, lastName, email, phone, country);
		Guest g = new Guest(firstName.trim(), lastName.trim(), email.trim().toLowerCase(), clean(phone), country.trim(),
				clean(documentNumber));
		g.setVip(vip);
		g = guests.save(g);
		events.save(new HotelEvent("GUEST", g.getId(), "CREATED", actor, "email=" + g.getEmail() + ", vip=" + vip,
				LocalDateTime.now()));
		if (sendWelcome)
			outbox.add("TO=" + g.getEmail() + "|SUBJECT=Welcome|BODY=Welcome " + g.getFirstName());
		return g;
	}

	Guest updateGuest(Long id, String firstName, String lastName, String email, String phone, String country,
			String documentNumber, boolean vip, String actor, boolean sendNotice) {
		Guest g = getGuest(id);
		validateGuest(id, firstName, lastName, email, phone, country);
		String changes = g.getEmail() + "->" + email;
		g.setFirstName(firstName.trim());
		g.setLastName(lastName.trim());
		g.setEmail(email.trim().toLowerCase());
		g.setPhone(clean(phone));
		g.setCountry(country.trim());
		g.setDocumentNumber(clean(documentNumber));
		g.setVip(vip);
		guests.save(g);
		events.save(new HotelEvent("GUEST", id, "UPDATED", actor, changes, LocalDateTime.now()));
		if (sendNotice)
			outbox.add("TO=" + g.getEmail() + "|SUBJECT=Profile updated|BODY=Your guest profile was updated");
		return g;
	}

	Guest getGuest(Long id) {
		return guests.findById(id).orElseThrow(() -> new IllegalArgumentException("Guest not found"));
	}

	List<Guest> allGuests() {
		return guests.findAllByOrderByLastNameAscFirstNameAsc();
	}

	private void validateGuest(Long guestId, String firstName, String lastName, String email, String phone,
			String country) {
		List<String> errors = new ArrayList<>();
		if (firstName == null || firstName.trim().length() < 2)
			errors.add("First name must contain at least 2 characters");
		if (lastName == null || lastName.trim().length() < 2)
			errors.add("Last name must contain at least 2 characters");
		if (email == null || !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))
			errors.add("Valid email is required");
		Optional<Guest> existing = email == null ? Optional.empty() : guests.findByEmailIgnoreCase(email.trim());
		if (existing.isPresent() && (guestId == null || !guestId.equals(existing.get().getId())))
			errors.add("Email already registered");
		if (phone != null && !phone.isBlank() && !phone.matches("[+0-9 ()-]{7,25}"))
			errors.add("Invalid phone");
		if (country == null || country.isBlank())
			errors.add("Country is required");
		if (!errors.isEmpty())
			throw new IllegalArgumentException(String.join("; ", errors));
	}

	private String clean(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}
}
