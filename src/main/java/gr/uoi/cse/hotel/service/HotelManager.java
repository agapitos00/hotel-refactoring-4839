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

	public HotelManager(RoomRepository rooms, GuestRepository guests, ReservationRepository reservations, PaymentRepository payments,
			EventRepository events) {
		this.rooms = rooms;
		this.guests = guests;
		this.reservations = reservations;
		this.payments = payments;
		this.events = events;
		guestService = new GuestService(guests, events, outbox);
		reports = new ReportService(reservations, events);
		housekeeping = new HousekeepingService(rooms, events);
		pricing = new PricingService(rooms);
	}

	public List<Reservation> searchReservations(String query, String status, LocalDate from, LocalDate to,
			String source, boolean unpaidOnly) {

		List<Reservation> result = new ArrayList<>(reservations.findAllByOrderByCheckInDateDesc());

		if (query != null && !query.isBlank()) {
			String searchQuery = query.trim().toLowerCase();
			result = result.stream()
					.filter(x -> x.getCode().toLowerCase().contains(searchQuery)
							|| x.getGuest().getFullName().toLowerCase().contains(searchQuery)
							|| x.getGuest().getEmail().toLowerCase().contains(searchQuery)
							|| x.getRoom().getNumber().toLowerCase().contains(searchQuery))
					.toList();

		}

		if (status != null && !status.isBlank() && !status.equals("ALL")) {
			ReservationStatus reservationStatus = ReservationStatus.valueOf(status);
			result = result.stream().filter(x -> x.getStatus() == reservationStatus).toList();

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
		Stay stay = booking.getStay();
		Room room = availableRoom(stay, null);
		PricingService.Price price = pricing.calculate(room, stay, guest.isVip());
		boolean hasDeposit = deposit != null && deposit.signum() > 0;
		Reservation reservation = reservations.save(newReservation(guest, booking, room, price, hasDeposit));

		if (hasDeposit)
			recordPaymentInternal(reservation, deposit, paymentMethod, "DEPOSIT-" + reservation.getCode(), booking.getActor());

		events.save(new HotelEvent("RESERVATION", reservation.getId(), "CREATED", booking.getActor(),
				"room=" + room.getNumber() + ", total=" + price.getTotal(), reservation.getCreatedAt()));
		if (sendConfirmation)
			outbox.add("TO=" + guest.getEmail() + "|SUBJECT=Reservation " + reservation.getCode() + "|BODY=Stay "
					+ stay.getCheckIn() + " to " + stay.getCheckOut() + ", total EUR " + price.getTotal());
		return reservation;
	}

	private Reservation newReservation(Guest guest, Booking booking, Room room, PricingService.Price price,
			boolean hasDeposit) {
		LocalDateTime now = LocalDateTime.now();
		Reservation reservation = new Reservation();
		reservation.setCode("RSV-" + now.format(DateTimeFormatter.ofPattern("yyMMddHHmmss")) + "-" + (reservations.count() + 1));
		reservation.setGuest(guest);
		applyBooking(reservation, booking, room, price);
		reservation.setPaidAmount(BigDecimal.ZERO);
		reservation.setPaymentStatus(PaymentStatus.UNPAID);
		reservation.setStatus(hasDeposit ? ReservationStatus.CONFIRMED : ReservationStatus.PENDING);
		reservation.setCreatedAt(now);
		reservation.setUpdatedAt(now);
		return reservation;
	}

	private void applyBooking(Reservation r, Booking booking, Room room, PricingService.Price price) {
		Stay stay = booking.getStay();
		r.setRoom(room);
		r.setCheckInDate(stay.getCheckIn());
		r.setCheckOutDate(stay.getCheckOut());
		r.setAdults(stay.getAdults());
		r.setChildren(stay.getChildren());
		r.setBreakfast(stay.getExtras().isBreakfast());
		r.setParking(stay.getExtras().isParking());
		r.setAirportTransfer(stay.getExtras().isAirportTransfer());
		r.setSpecialRequests(clean(booking.getSpecialRequests()));
		r.setSource(booking.getSource());
		applyPrice(r, price);
	}

	public Reservation updateReservation(Long id, Booking booking, boolean notifyGuest) {
		Reservation reservation = getReservation(id);
		Stay stay = booking.getStay();

		validateBooking(booking, new ArrayList<>());
		if (reservation.getStatus() == ReservationStatus.CHECKED_OUT || reservation.getStatus() == ReservationStatus.CANCELLED)
			throw new IllegalStateException("Completed or cancelled reservation cannot be edited");

		Room room = availableRoom(stay, id);

		PricingService.Price price = pricing.calculate(room, stay, reservation.getGuest().isVip());
		BigDecimal total = price.getTotal();

		String changes = "room=" + reservation.getRoom().getNumber() + "->" + room.getNumber() + ", dates=" + reservation.getCheckInDate()
				+ "/" + reservation.getCheckOutDate() + "->" + stay.getCheckIn() + "/" + stay.getCheckOut() + ", total=" + reservation.getTotalAmount() + "->"
				+ total;

		applyBooking(reservation, booking, room, price);
		updatePaymentStatus(reservation);
		reservation.setUpdatedAt(LocalDateTime.now());
		reservations.save(reservation);
		events.save(new HotelEvent("RESERVATION", id, "UPDATED", booking.getActor(), changes, LocalDateTime.now()));
		if (notifyGuest)
			outbox.add("TO=" + reservation.getGuest().getEmail() + "|SUBJECT=Reservation updated|BODY=" + changes);
		return reservation;

	}

	private void validateBooking(Booking booking, List<String> errors) {
		Stay stay = booking.getStay();
		if (stay.getRoomId() == null)
			errors.add("Room is required");
		if (stay.getCheckIn() == null)
			errors.add("Check-in date is required");
		if (stay.getCheckOut() == null)
			errors.add("Check-out date is required");

		if (stay.getCheckIn() != null && stay.getCheckOut() != null && !stay.getCheckOut().isAfter(stay.getCheckIn()))
			errors.add("Check-out must be after check-in");
		if (stay.getCheckIn() != null && stay.getCheckIn().isBefore(LocalDate.now()))
			errors.add("Check-in cannot be in the past");

		if (stay.getAdults() < 1)
			errors.add("At least one adult is required");
		if (stay.getChildren() < 0)
			errors.add("Children cannot be negative");
		if (booking.getSpecialRequests() != null && booking.getSpecialRequests().length() > 1000)
			errors.add("Special requests must not exceed 1000 characters");
		if (booking.getSource() == null || !List.of("DIRECT", "PHONE", "BOOKING_SITE", "AGENCY").contains(booking.getSource()))
			errors.add("A valid booking.source() is required");

		if (!errors.isEmpty())
			throw new IllegalArgumentException(String.join("; ", errors));
	}

	private Room availableRoom(Stay stay, Long excludeId) {
		Long roomId = stay.getRoomId();
		Room room = rooms.findById(roomId).orElseThrow(() -> new IllegalArgumentException("Room not found"));
		if (!room.isActive())
			throw new IllegalStateException("Inactive room cannot be reserved");
		if (stay.getAdults() + stay.getChildren() > room.getCapacity())
			throw new IllegalArgumentException("Guest count exceeds room capacity");

		for (Reservation booking : reservations.overlapping(roomId, stay.getCheckIn(), stay.getCheckOut())) {
			if (excludeId == null || !excludeId.equals(booking.getId()))
				throw new IllegalStateException("Room is not available for these dates");
		}
		return room;
	}

	private void applyPrice(Reservation reservation, PricingService.Price price) {
		reservation.setRoomAmount(price.getRoomAmount());
		reservation.setExtrasAmount(price.getExtras());
		reservation.setDiscountAmount(price.getDiscount());
		reservation.setTotalAmount(price.getTotal());
	}

	public Reservation cancelReservation(Long id, String reason, boolean waiveFee, boolean refund, String actor,
			boolean notifyGuest) {

		Reservation reservation = getReservation(id);
		if (reservation.getStatus() == ReservationStatus.CHECKED_IN || reservation.getStatus() == ReservationStatus.CHECKED_OUT)
			throw new IllegalStateException("Checked-in or completed stay cannot be cancelled");
		if (reservation.getStatus() == ReservationStatus.CANCELLED)
			throw new IllegalStateException("Reservation is already cancelled");
		if (reason == null || reason.trim().length() < 5)
			throw new IllegalArgumentException("Cancellation reason must have at least 5 characters");

		BigDecimal fee = BigDecimal.ZERO;
		long days = Duration.between(LocalDate.now().atStartOfDay(), reservation.getCheckInDate().atStartOfDay()).toDays();
		if (!waiveFee) {
			if (days < 1)
				fee = reservation.getTotalAmount();
			else if (days < 3)
				fee = reservation.getTotalAmount().multiply(new BigDecimal("0.50"));
			else if (days < 7)
				fee = reservation.getRoomAmount().divide(
						new BigDecimal(
								Math.max(1,
										Duration.between(reservation.getCheckInDate().atStartOfDay(),
												reservation.getCheckOutDate().atStartOfDay()).toDays())),
						2, RoundingMode.HALF_UP);

		}

		BigDecimal refundAmount = BigDecimal.ZERO;
		if (refund)
			refundAmount = reservation.getPaidAmount().subtract(fee).max(BigDecimal.ZERO);

		if (refundAmount.signum() > 0) {
			payments.save(new Payment(reservation, refundAmount.negate(), "REFUND", "CANCEL-" + reservation.getCode(), LocalDateTime.now(),
					true));
			reservation.setPaidAmount(reservation.getPaidAmount().subtract(refundAmount));
			reservation.setPaymentStatus(PaymentStatus.REFUNDED);

		}

		reservation.setStatus(ReservationStatus.CANCELLED);
		reservation.setUpdatedAt(LocalDateTime.now());
		reservations.save(reservation);
		events.save(new HotelEvent("RESERVATION", id, "CANCELLED", actor,
				"reason=" + reason.trim() + ", fee=" + fee + ", refund=" + refundAmount, LocalDateTime.now()));
		if (notifyGuest)
			outbox.add("TO=" + reservation.getGuest().getEmail() + "|SUBJECT=Reservation cancelled|BODY=Cancellation fee EUR "
					+ fee + ", refund EUR " + refundAmount);
		return reservation;

	}

	public Reservation checkIn(Long id, int actualAdults, int actualChildren, String documentNumber,
			boolean roomInspected, String notes, String actor, boolean sendWelcome) {

		Reservation reservation = getReservation(id);
		if (reservation.getStatus() != ReservationStatus.CONFIRMED)
			throw new IllegalStateException("Only confirmed reservations can check in");
		if (!LocalDate.now().equals(reservation.getCheckInDate()))
			throw new IllegalStateException("Check-in is allowed only on arrival date");
		if (actualAdults < 1 || actualChildren < 0 || actualAdults + actualChildren > reservation.getRoom().getCapacity())
			throw new IllegalArgumentException("Invalid guest count");
		if (documentNumber == null || documentNumber.trim().length() < 5)
			throw new IllegalArgumentException("Identity document is required");
		if (!roomInspected || !reservation.getRoom().isClean())
			throw new IllegalStateException("Room must be inspected and clean");

		reservation.setAdults(actualAdults);
		reservation.setChildren(actualChildren);
		reservation.getGuest().setDocumentNumber(documentNumber.trim());
		reservation.setStatus(ReservationStatus.CHECKED_IN);
		reservation.setActualCheckIn(LocalDateTime.now());
		reservation.setUpdatedAt(LocalDateTime.now());
		reservation.getRoom().setClean(false);
		reservations.save(reservation);
		guests.save(reservation.getGuest());
		rooms.save(reservation.getRoom());
		events.save(new HotelEvent("RESERVATION", id, "CHECKED_IN", actor,
				"guests=" + (actualAdults + actualChildren) + ", notes=" + clean(notes), LocalDateTime.now()));
		if (sendWelcome)
			outbox.add("TO=" + reservation.getGuest().getEmail() + "|SUBJECT=Welcome|BODY=Welcome to our hotel. Room "
					+ reservation.getRoom().getNumber());
		return reservation;

	}

	public Reservation checkOut(Long id, BigDecimal minibar, BigDecimal damages, BigDecimal lateFee,
			String paymentMethod, String paymentReference, String actor, boolean emailInvoice) {

		Reservation reservation = getReservation(id);
		if (reservation.getStatus() != ReservationStatus.CHECKED_IN)
			throw new IllegalStateException("Only checked-in reservations can check out");
		if (minibar == null || minibar.signum() < 0 || damages == null || damages.signum() < 0 || lateFee == null
				|| lateFee.signum() < 0)
			throw new IllegalArgumentException("Charges cannot be negative");
		BigDecimal charges = minibar.add(damages).add(lateFee);
		reservation.setTotalAmount(reservation.getTotalAmount().add(charges));
		BigDecimal balance = reservation.getTotalAmount().subtract(reservation.getPaidAmount());
		if (balance.signum() > 0)
			recordPaymentInternal(reservation, balance, paymentMethod, paymentReference, actor);
		reservation.setStatus(ReservationStatus.CHECKED_OUT);
		reservation.setActualCheckOut(LocalDateTime.now());
		reservation.setUpdatedAt(LocalDateTime.now());
		reservation.getRoom().setClean(false);
		reservation.getGuest().setStays(reservation.getGuest().getStays() + 1);
		reservation.getGuest().setLoyaltyPoints(reservation.getGuest().getLoyaltyPoints() + reservation.getTotalAmount().intValue() / 10);
		reservations.save(reservation);
		rooms.save(reservation.getRoom());
		guests.save(reservation.getGuest());
		events.save(new HotelEvent("RESERVATION", id, "CHECKED_OUT", actor,
				"extra charges=" + charges + ", total=" + reservation.getTotalAmount(), LocalDateTime.now()));
		if (emailInvoice)
			outbox.add("TO=" + reservation.getGuest().getEmail() + "|SUBJECT=Invoice " + reservation.getCode() + "|BODY=Total EUR "
					+ reservation.getTotalAmount() + ", paid EUR " + reservation.getPaidAmount());
		return reservation;

	}

	public Payment recordPayment(Long id, BigDecimal amount, String method, String reference, String actor,
			boolean sendReceipt) {
		Reservation reservation = getReservation(id);
		Payment payment = recordPaymentInternal(reservation, amount, method, reference, actor);
		if (sendReceipt)
			outbox.add("TO=" + reservation.getGuest().getEmail() + "|SUBJECT=Payment receipt|BODY=Received EUR " + amount
					+ " for " + reservation.getCode());
		return payment;

	}

	private void updatePaymentStatus(Reservation reservation) {
		BigDecimal paid = reservation.getPaidAmount();
		if (paid.signum() == 0)
			reservation.setPaymentStatus(PaymentStatus.UNPAID);
		else if (paid.compareTo(reservation.getTotalAmount()) < 0)
			reservation.setPaymentStatus(PaymentStatus.PARTIALLY_PAID);
		else
			reservation.setPaymentStatus(PaymentStatus.PAID);
	}

	private Payment recordPaymentInternal(Reservation r, BigDecimal amount, String method, String reference,
			String actor) {
		if (amount == null || amount.signum() <= 0)
			throw new IllegalArgumentException("Payment amount must be positive");
		if (method == null || !List.of("CASH", "CARD", "BANK_TRANSFER").contains(method))
			throw new IllegalArgumentException("Invalid payment method");
		if (reference == null || reference.isBlank())
			throw new IllegalArgumentException("Payment reference is required");
		Payment payment = payments.save(new Payment(r, amount, method, reference.trim(), LocalDateTime.now(), false));
		r.setPaidAmount(r.getPaidAmount().add(amount));
		updatePaymentStatus(r);
		if (r.getStatus() == ReservationStatus.PENDING)
			r.setStatus(ReservationStatus.CONFIRMED);
		reservations.save(r);
		events.save(new HotelEvent("PAYMENT", payment.getId(), "RECEIVED", actor,
				"reservation=" + r.getCode() + ", amount=" + amount, LocalDateTime.now()));
		return payment;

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
