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
		Guest guest = new Guest(firstName.trim(), lastName.trim(), email.trim().toLowerCase(), clean(phone), country.trim(),
				clean(documentNumber));
		guest.setVip(vip);
		guest = guests.save(guest);
		events.save(new HotelEvent("GUEST", guest.getId(), "CREATED", actor, "email=" + guest.getEmail() + ", vip=" + vip,
				LocalDateTime.now()));
		if (sendWelcome)
			outbox.add("TO=" + guest.getEmail() + "|SUBJECT=Welcome|BODY=Welcome " + guest.getFirstName());
		return guest;
	}

	Guest updateGuest(Long id, String firstName, String lastName, String email, String phone, String country,
			String documentNumber, boolean vip, String actor, boolean sendNotice) {
		Guest guest = getGuest(id);
		validateGuest(id, firstName, lastName, email, phone, country);
		String changes = guest.getEmail() + "->" + email;
		guest.setFirstName(firstName.trim());
		guest.setLastName(lastName.trim());
		guest.setEmail(email.trim().toLowerCase());
		guest.setPhone(clean(phone));
		guest.setCountry(country.trim());
		guest.setDocumentNumber(clean(documentNumber));
		guest.setVip(vip);
		guests.save(guest);
		events.save(new HotelEvent("GUEST", id, "UPDATED", actor, changes, LocalDateTime.now()));
		if (sendNotice)
			outbox.add("TO=" + guest.getEmail() + "|SUBJECT=Profile updated|BODY=Your guest profile was updated");
		return guest;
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
