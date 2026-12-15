package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.repository.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
@Transactional
public class HotelManager {

	private final RoomRepository rooms;
	private final GuestRepository guests;
	private final ReservationRepository reservations;

	private final PaymentRepository payments;
	private final EventRepository events;
	private final List<String> outbox = new CopyOnWriteArrayList<>();

	private final GuestService guestService;
	private final ReportService reports;
	private final HousekeepingService housekeeping;
	private final PricingService pricing;

	public HotelManager(RoomRepository r, GuestRepository g, ReservationRepository b, PaymentRepository p,
			EventRepository e) {
		rooms = r;
		guests = g;
		reservations = b;
		payments = p;
		events = e;
		guestService = new GuestService(guests, events, outbox);
		reports = new ReportService(reservations, events);
		housekeeping = new HousekeepingService(rooms, events);
		pricing = new PricingService(rooms);
	}

	public List<Reservation> searchReservations(String query, String status, LocalDate from, LocalDate to,
			String source, boolean unpaidOnly) {

		List<Reservation> result = new ArrayList<>(reservations.findAllByOrderByCheckInDateDesc());

		if (query != null && !query.isBlank()) {
			String q = query.trim().toLowerCase();
			result = result.stream()
					.filter(x -> x.getCode().toLowerCase().contains(q)
							|| x.getGuest().getFullName().toLowerCase().contains(q)
							|| x.getGuest().getEmail().toLowerCase().contains(q)
							|| x.getRoom().getNumber().toLowerCase().contains(q))
					.toList();

		}

		if (status != null && !status.isBlank() && !status.equals("ALL")) {
			ReservationStatus s = ReservationStatus.valueOf(status);
			result = result.stream().filter(x -> x.getStatus() == s).toList();

		}

		if (from != null)
			result = result.stream().filter(x -> !x.getCheckOutDate().isBefore(from)).toList();

		if (to != null)
			result = result.stream().filter(x -> !x.getCheckInDate().isAfter(to)).toList();

		if (source != null && !source.isBlank() && !source.equals("ALL"))
			result = result.stream().filter(x -> source.equalsIgnoreCase(x.getSource())).toList();

		if (unpaidOnly)
			result = result.stream().filter(
					x -> x.getPaymentStatus() != PaymentStatus.PAID && x.getStatus() != ReservationStatus.CANCELLED)
					.toList();

		return result;

	}

	public BigDecimal quoteReservation(Stay stay, boolean vip) {
		return pricing.quoteReservation(stay, vip);
	}

	public Reservation createReservation(Long guestId, Booking booking, BigDecimal deposit,
			String paymentMethod, boolean sendConfirmation) {
		List<String> errors = new ArrayList<>();
		if (guestId == null)
			errors.add("Guest is required");
		validateBooking(booking, errors);

		Guest guest = getGuest(guestId);
		Stay stay = booking.stay();
		Room room = availableRoom(stay, null);
		PricingService.Price price = pricing.calculate(room, stay, guest.isVip());
		boolean hasDeposit = deposit != null && deposit.signum() > 0;
		Reservation r = reservations.save(newReservation(guest, booking, room, price, hasDeposit));

		if (hasDeposit)
			recordPaymentInternal(r, deposit, paymentMethod, "DEPOSIT-" + r.getCode(), booking.actor());

		events.save(new HotelEvent("RESERVATION", r.getId(), "CREATED", booking.actor(),
				"room=" + room.getNumber() + ", total=" + price.total(), r.getCreatedAt()));
		if (sendConfirmation)
			outbox.add("TO=" + guest.getEmail() + "|SUBJECT=Reservation " + r.getCode() + "|BODY=Stay "
					+ stay.checkIn() + " to " + stay.checkOut() + ", total EUR " + price.total());
		return r;
	}

	private Reservation newReservation(Guest guest, Booking booking, Room room, PricingService.Price price,
			boolean hasDeposit) {
		LocalDateTime now = LocalDateTime.now();
		Reservation r = new Reservation();
		r.setCode("RSV-" + now.format(DateTimeFormatter.ofPattern("yyMMddHHmmss")) + "-" + (reservations.count() + 1));
		r.setGuest(guest);
		applyBooking(r, booking, room, price);
		r.setPaidAmount(BigDecimal.ZERO);
		r.setPaymentStatus(PaymentStatus.UNPAID);
		r.setStatus(hasDeposit ? ReservationStatus.CONFIRMED : ReservationStatus.PENDING);
		r.setCreatedAt(now);
		r.setUpdatedAt(now);
		return r;
	}

	private void applyBooking(Reservation r, Booking booking, Room room, PricingService.Price price) {
		Stay stay = booking.stay();
		r.setRoom(room);
		r.setCheckInDate(stay.checkIn());
		r.setCheckOutDate(stay.checkOut());
		r.setAdults(stay.adults());
		r.setChildren(stay.children());
		r.setBreakfast(stay.extras().breakfast());
		r.setParking(stay.extras().parking());
		r.setAirportTransfer(stay.extras().airportTransfer());
		r.setSpecialRequests(clean(booking.specialRequests()));
		r.setSource(booking.source());
		applyPrice(r, price);
	}

	public Reservation updateReservation(Long id, Booking booking, boolean notifyGuest) {
		Reservation r = getReservation(id);
		Stay stay = booking.stay();

		validateBooking(booking, new ArrayList<>());
		if (r.getStatus() == ReservationStatus.CHECKED_OUT || r.getStatus() == ReservationStatus.CANCELLED)
			throw new IllegalStateException("Completed or cancelled reservation cannot be edited");

		Room room = availableRoom(stay, id);

		PricingService.Price price = pricing.calculate(room, stay, r.getGuest().isVip());
		BigDecimal total = price.total();

		String changes = "room=" + r.getRoom().getNumber() + "->" + room.getNumber() + ", dates=" + r.getCheckInDate()
				+ "/" + r.getCheckOutDate() + "->" + stay.checkIn() + "/" + stay.checkOut() + ", total=" + r.getTotalAmount() + "->"
				+ total;

		applyBooking(r, booking, room, price);
		r.setUpdatedAt(LocalDateTime.now());
		reservations.save(r);
		events.save(new HotelEvent("RESERVATION", id, "UPDATED", booking.actor(), changes, LocalDateTime.now()));
		if (notifyGuest)
			outbox.add("TO=" + r.getGuest().getEmail() + "|SUBJECT=Reservation updated|BODY=" + changes);
		return r;

	}

	private void validateBooking(Booking booking, List<String> errors) {
		Stay stay = booking.stay();
		if (stay.roomId() == null)
			errors.add("Room is required");
		if (stay.checkIn() == null)
			errors.add("Check-in date is required");
		if (stay.checkOut() == null)
			errors.add("Check-out date is required");

		if (stay.checkIn() != null && stay.checkOut() != null && !stay.checkOut().isAfter(stay.checkIn()))
			errors.add("Check-out must be after check-in");
		if (stay.checkIn() != null && stay.checkIn().isBefore(LocalDate.now()))
			errors.add("Check-in cannot be in the past");

		if (stay.adults() < 1)
			errors.add("At least one adult is required");
		if (stay.children() < 0)
			errors.add("Children cannot be negative");
		if (booking.specialRequests() != null && booking.specialRequests().length() > 1000)
			errors.add("Special requests must not exceed 1000 characters");
		if (booking.source() == null || !List.of("DIRECT", "PHONE", "BOOKING_SITE", "AGENCY").contains(booking.source()))
			errors.add("A valid booking.source() is required");

		if (!errors.isEmpty())
			throw new IllegalArgumentException(String.join("; ", errors));
	}

	private Room availableRoom(Stay stay, Long excludeId) {
		Long roomId = stay.roomId();
		Room room = rooms.findById(roomId).orElseThrow(() -> new IllegalArgumentException("Room not found"));
		if (!room.isActive())
			throw new IllegalStateException("Inactive room cannot be reserved");
		if (stay.adults() + stay.children() > room.getCapacity())
			throw new IllegalArgumentException("Guest count exceeds room capacity");

		for (Reservation booking : reservations.overlapping(roomId, stay.checkIn(), stay.checkOut())) {
			if (excludeId == null || !excludeId.equals(booking.getId()))
				throw new IllegalStateException("Room is not available for these dates");
		}
		return room;
	}

	private void applyPrice(Reservation reservation, PricingService.Price price) {
		reservation.setRoomAmount(price.roomAmount());
		reservation.setExtrasAmount(price.extras());
		reservation.setDiscountAmount(price.discount());
		reservation.setTotalAmount(price.total());
	}

	public Reservation cancelReservation(Long id, String reason, boolean waiveFee, boolean refund, String actor,
			boolean notifyGuest) {

		Reservation r = getReservation(id);
		if (r.getStatus() == ReservationStatus.CHECKED_IN || r.getStatus() == ReservationStatus.CHECKED_OUT)
			throw new IllegalStateException("Checked-in or completed stay cannot be cancelled");
		if (r.getStatus() == ReservationStatus.CANCELLED)
			throw new IllegalStateException("Reservation is already cancelled");
		if (reason == null || reason.trim().length() < 5)
			throw new IllegalArgumentException("Cancellation reason must have at least 5 characters");

		BigDecimal fee = BigDecimal.ZERO;
		long days = Duration.between(LocalDate.now().atStartOfDay(), r.getCheckInDate().atStartOfDay()).toDays();
		if (!waiveFee) {
			if (days < 1)
				fee = r.getTotalAmount();
			else if (days < 3)
				fee = r.getTotalAmount().multiply(new BigDecimal("0.50"));
			else if (days < 7)
				fee = r.getRoomAmount().divide(
						new BigDecimal(
								Math.max(1,
										Duration.between(r.getCheckInDate().atStartOfDay(),
												r.getCheckOutDate().atStartOfDay()).toDays())),
						2, RoundingMode.HALF_UP);

		}

		BigDecimal refundAmount = r.getPaidAmount().subtract(fee).max(BigDecimal.ZERO);
		if (refund && refundAmount.compareTo(BigDecimal.ZERO) > 0) {
			payments.save(new Payment(r, refundAmount.negate(), "REFUND", "CANCEL-" + r.getCode(), LocalDateTime.now(),
					true));
			r.setPaidAmount(r.getPaidAmount().subtract(refundAmount));
			r.setPaymentStatus(PaymentStatus.REFUNDED);

		}

		r.setStatus(ReservationStatus.CANCELLED);
		r.setUpdatedAt(LocalDateTime.now());
		reservations.save(r);
		events.save(new HotelEvent("RESERVATION", id, "CANCELLED", actor,
				"reason=" + reason.trim() + ", fee=" + fee + ", refund=" + refundAmount, LocalDateTime.now()));
		if (notifyGuest)
			outbox.add("TO=" + r.getGuest().getEmail() + "|SUBJECT=Reservation cancelled|BODY=Cancellation fee EUR "
					+ fee + ", refund EUR " + refundAmount);
		return r;

	}

	public Reservation checkIn(Long id, int actualAdults, int actualChildren, String documentNumber,
			boolean roomInspected, String notes, String actor, boolean sendWelcome) {

		Reservation r = getReservation(id);
		if (r.getStatus() != ReservationStatus.CONFIRMED)
			throw new IllegalStateException("Only confirmed reservations can check in");
		if (!LocalDate.now().equals(r.getCheckInDate()))
			throw new IllegalStateException("Check-in is allowed only on arrival date");
		if (actualAdults < 1 || actualAdults + actualChildren > r.getRoom().getCapacity())
			throw new IllegalArgumentException("Invalid guest count");
		if (documentNumber == null || documentNumber.trim().length() < 5)
			throw new IllegalArgumentException("Identity document is required");
		if (!roomInspected || !r.getRoom().isClean())
			throw new IllegalStateException("Room must be inspected and clean");

		r.setAdults(actualAdults);
		r.setChildren(actualChildren);
		r.getGuest().setDocumentNumber(documentNumber.trim());
		r.setStatus(ReservationStatus.CHECKED_IN);
		r.setActualCheckIn(LocalDateTime.now());
		r.setUpdatedAt(LocalDateTime.now());
		r.getRoom().setClean(false);
		reservations.save(r);
		guests.save(r.getGuest());
		rooms.save(r.getRoom());
		events.save(new HotelEvent("RESERVATION", id, "CHECKED_IN", actor,
				"guests=" + (actualAdults + actualChildren) + ", notes=" + clean(notes), LocalDateTime.now()));
		if (sendWelcome)
			outbox.add("TO=" + r.getGuest().getEmail() + "|SUBJECT=Welcome|BODY=Welcome to our hotel. Room "
					+ r.getRoom().getNumber());
		return r;

	}

	public Reservation checkOut(Long id, BigDecimal minibar, BigDecimal damages, BigDecimal lateFee,
			String paymentMethod, String paymentReference, String actor, boolean emailInvoice) {

		Reservation r = getReservation(id);
		if (r.getStatus() != ReservationStatus.CHECKED_IN)
			throw new IllegalStateException("Only checked-in reservations can check out");
		if (minibar == null || minibar.signum() < 0 || damages == null || damages.signum() < 0 || lateFee == null
				|| lateFee.signum() < 0)
			throw new IllegalArgumentException("Charges cannot be negative");
		BigDecimal charges = minibar.add(damages).add(lateFee);
		r.setTotalAmount(r.getTotalAmount().add(charges));
		BigDecimal balance = r.getTotalAmount().subtract(r.getPaidAmount());
		if (balance.signum() > 0)
			recordPaymentInternal(r, balance, paymentMethod, paymentReference, actor);
		r.setStatus(ReservationStatus.CHECKED_OUT);
		r.setActualCheckOut(LocalDateTime.now());
		r.setUpdatedAt(LocalDateTime.now());
		r.getRoom().setClean(false);
		r.getGuest().setStays(r.getGuest().getStays() + 1);
		r.getGuest().setLoyaltyPoints(r.getGuest().getLoyaltyPoints() + r.getTotalAmount().intValue() / 10);
		reservations.save(r);
		rooms.save(r.getRoom());
		guests.save(r.getGuest());
		events.save(new HotelEvent("RESERVATION", id, "CHECKED_OUT", actor,
				"extra charges=" + charges + ", total=" + r.getTotalAmount(), LocalDateTime.now()));
		if (emailInvoice)
			outbox.add("TO=" + r.getGuest().getEmail() + "|SUBJECT=Invoice " + r.getCode() + "|BODY=Total EUR "
					+ r.getTotalAmount() + ", paid EUR " + r.getPaidAmount());
		return r;

	}

	public Payment recordPayment(Long id, BigDecimal amount, String method, String reference, String actor,
			boolean sendReceipt) {
		Reservation r = getReservation(id);
		Payment p = recordPaymentInternal(r, amount, method, reference, actor);
		if (sendReceipt)
			outbox.add("TO=" + r.getGuest().getEmail() + "|SUBJECT=Payment receipt|BODY=Received EUR " + amount
					+ " for " + r.getCode());
		return p;

	}

	private Payment recordPaymentInternal(Reservation r, BigDecimal amount, String method, String reference,
			String actor) {
		if (amount == null || amount.signum() <= 0)
			throw new IllegalArgumentException("Payment amount must be positive");
		if (method == null || !List.of("CASH", "CARD", "BANK_TRANSFER").contains(method))
			throw new IllegalArgumentException("Invalid payment method");
		if (reference == null || reference.isBlank())
			throw new IllegalArgumentException("Payment reference is required");
		Payment p = payments.save(new Payment(r, amount, method, reference.trim(), LocalDateTime.now(), false));
		r.setPaidAmount(r.getPaidAmount().add(amount));
		r.setPaymentStatus(r.getPaidAmount().compareTo(r.getTotalAmount()) >= 0 ? PaymentStatus.PAID
				: PaymentStatus.PARTIALLY_PAID);
		if (r.getStatus() == ReservationStatus.PENDING)
			r.setStatus(ReservationStatus.CONFIRMED);
		reservations.save(r);
		events.save(new HotelEvent("PAYMENT", p.getId(), "RECEIVED", actor,
				"reservation=" + r.getCode() + ", amount=" + amount, LocalDateTime.now()));
		return p;

	}

	public Guest createGuest(String firstName, String lastName, String email, String phone, String country,
			String documentNumber, boolean vip, String actor, boolean sendWelcome) {
		return guestService.createGuest(firstName, lastName, email, phone, country, documentNumber,
				vip, actor, sendWelcome);
	}

	public Guest updateGuest(Long id, String firstName, String lastName, String email, String phone, String country,
			String documentNumber, boolean vip, String actor, boolean sendNotice) {
		return guestService.updateGuest(id, firstName, lastName, email, phone, country, documentNumber,
				vip, actor, sendNotice);
	}

	public String managementReport(LocalDate from, LocalDate to, boolean includeCancelled, boolean details,
			String format) {
		return reports.managementReport(from, to, includeCancelled, details, format);
	}

	public void markRoomClean(Long id, boolean inspected, String employee) {
		housekeeping.markRoomClean(id, inspected, employee);
	}

	public Reservation getReservation(Long id) {
		return reservations.findById(id).orElseThrow(() -> new IllegalArgumentException("Reservation not found"));

	}

	public Guest getGuest(Long id) {
		return guestService.getGuest(id);
	}

	public List<Room> allRooms() {
		return rooms.findAll();

	}

	public List<Room> activeRooms() {
		return rooms.findByActiveTrueOrderByNumber();

	}

	public List<Guest> allGuests() {
		return guestService.allGuests();
	}

	public List<Reservation> allReservations() {
		return reservations.findAllByOrderByCheckInDateDesc();

	}

	public List<Payment> payments(Long id) {
		return payments.findByReservationIdOrderByPaidAt(id);

	}

	public List<HotelEvent> events() {
		return events.findTop100ByOrderByOccurredAtDesc();

	}

	public List<String> outbox() {
		return List.copyOf(outbox);

	}

	public void clearOutbox() {
		outbox.clear();

	}

	private String clean(String s) {
		return s == null || s.isBlank() ? null : s.trim();

	}

}
