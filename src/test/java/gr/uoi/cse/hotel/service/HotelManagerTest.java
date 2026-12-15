package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.repository.*;
import org.junit.jupiter.api.*;
import org.mockito.*;
import org.springframework.test.util.ReflectionTestUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HotelManagerTest {

	RoomRepository rooms = mock(RoomRepository.class);
	GuestRepository guests = mock(GuestRepository.class);
	ReservationRepository reservations = mock(ReservationRepository.class);
	PaymentRepository payments = mock(PaymentRepository.class);
	EventRepository events = mock(EventRepository.class);
	HotelManager manager;

	Room room;
	Guest guest;

	@BeforeEach
	void setup() {
		manager = new HotelManager(rooms, guests, reservations, payments, events);
		room = new Room("102", RoomType.DOUBLE, 2, new BigDecimal("100"));
		guest = new Guest("Maria", "Doe", "maria@example.com", "6900000000", "Greece", "AA123");
		when(rooms.findById(1L)).thenReturn(Optional.of(room));
		when(guests.findById(1L)).thenReturn(Optional.of(guest));
		when(reservations.overlapping(anyLong(), any(), any())).thenReturn(List.of());
		when(reservations.save(any())).thenAnswer(x -> x.getArgument(0));
		when(guests.save(any())).thenAnswer(x -> x.getArgument(0));
		when(payments.save(any())).thenAnswer(x -> x.getArgument(0));

	}

	@Test
	void testInvalidStayDates() {
		Stay stay = new Stay(1L, LocalDate.of(2027, 1, 4), LocalDate.of(2027, 1, 3), 1, 0,
				new Extras(false, false, false), null);
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> manager.quoteReservation(stay, false));
		assertTrue(e.getMessage().contains("Check-out"));

	}

	@Test
	void testRoomCapacity() {
		Stay stay = new Stay(1L, LocalDate.of(2027, 1, 4), LocalDate.of(2027, 1, 6), 2, 1,
				new Extras(false, false, false), null);
		assertThrows(IllegalArgumentException.class, () -> manager.quoteReservation(stay, false));

	}

	@Test
	void testWeeknightRate() {
		Stay stay = new Stay(1L, LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 3), 1, 0,
				new Extras(false, false, false), null);
		BigDecimal result = manager.quoteReservation(stay, false);
		assertEquals(new BigDecimal("200.00"), result);

	}

	@Test
	void testBreakfastCost() {
		Stay stay = new Stay(1L, LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 3), 2, 0,
				new Extras(true, false, false), null);
		BigDecimal result = manager.quoteReservation(stay, false);
		assertEquals(new BigDecimal("248.00"), result);

	}

	@Test
	void testVipDiscount() {
		Stay stay = new Stay(1L, LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 3), 1, 0,
				new Extras(true, false, false), null);
		BigDecimal result = manager.quoteReservation(stay, true);
		assertEquals(new BigDecimal("201.60"), result);

	}

	@Test
	void testFridaySurcharge() {
		Stay stay = new Stay(1L, LocalDate.of(2027, 2, 5), LocalDate.of(2027, 2, 6), 1, 0,
				new Extras(false, false, false), null);
		BigDecimal result = manager.quoteReservation(stay, false);
		assertEquals(new BigDecimal("115.00"), result);

	}

	@Test
	void testPriceConsistency() {
		room.setBasePrice(new BigDecimal("99.98"));
		guest.setVip(true);
		LocalDate start = LocalDate.of(LocalDate.now().getYear() + 1, 7, 1);
		LocalDate end = start.plusDays(7);

		Stay stay = new Stay(1L, start, end, 1, 1,
				new Extras(true, true, true), "SUMMER10");
		BigDecimal quote = manager.quoteReservation(stay, true);
		Reservation booking = manager.createReservation(1L, new Booking(stay,
				null, "DIRECT", "test"), BigDecimal.ZERO, "CARD", false);

		// Rounding the room and discount before subtracting would give 988.02.
		assertEquals(new BigDecimal("988.01"), quote);
		assertEquals(quote, booking.getTotalAmount());
		assertEquals(new BigDecimal("1021.80"), booking.getRoomAmount());
		assertEquals(new BigDecimal("269"), booking.getExtrasAmount());
		assertEquals(new BigDecimal("302.78"), booking.getDiscountAmount());

		when(reservations.findById(1L)).thenReturn(Optional.of(booking));
		Stay editedStay = new Stay(1L, start, end, 1, 1,
				new Extras(true, true, false), "SUMMER10");
		Reservation updated = manager.updateReservation(1L, new Booking(editedStay,
				null, "DIRECT", "test"), false);
		assertEquals(new BigDecimal("224"), updated.getExtrasAmount());
		assertEquals(new BigDecimal("298.28"), updated.getDiscountAmount());
		assertEquals(new BigDecimal("947.51"), updated.getTotalAmount());
	}

	@Test
	void testOverlappingReservations() {
		when(reservations.overlapping(anyLong(), any(), any())).thenReturn(List.of(new Reservation()));
		Stay stay = new Stay(1L, LocalDate.now().plusDays(5), LocalDate.now().plusDays(7), 1, 0,
				new Extras(false, false, false), null);
		assertThrows(IllegalStateException.class,
				() -> manager.createReservation(1L, new Booking(stay,
				null, "DIRECT", "test"), BigDecimal.ZERO, "CARD", false));

	}

	@Test
	void testBookingWithoutDeposit() {
		Stay stay = new Stay(1L, LocalDate.now().plusDays(30), LocalDate.now().plusDays(32), 1, 0,
				new Extras(false, false, false), null);
		Reservation result = manager.createReservation(1L, new Booking(stay,
				"quiet", "DIRECT", "test"), BigDecimal.ZERO, "CARD", true);
		assertEquals(ReservationStatus.PENDING, result.getStatus());
		assertEquals(PaymentStatus.UNPAID, result.getPaymentStatus());
		assertEquals(BigDecimal.ZERO, result.getPaidAmount());
		assertEquals(1, manager.outbox().size());
		verify(events).save(any(HotelEvent.class));

	}

	@Test
	void testPartialPaymentConfirmsBooking() {
		Reservation r = reservation(ReservationStatus.PENDING, new BigDecimal("200"));
		when(reservations.findById(5L)).thenReturn(Optional.of(r));
		manager.recordPayment(5L, new BigDecimal("50"), "CARD", "TX-1", "test", false);
		assertEquals(ReservationStatus.CONFIRMED, r.getStatus());
		assertEquals(PaymentStatus.PARTIALLY_PAID, r.getPaymentStatus());
		assertEquals(new BigDecimal("50"), r.getPaidAmount());

	}

	@Test
	void testFullPayment() {
		Reservation r = reservation(ReservationStatus.CONFIRMED, new BigDecimal("200"));
		r.setPaidAmount(new BigDecimal("50"));
		when(reservations.findById(5L)).thenReturn(Optional.of(r));
		manager.recordPayment(5L, new BigDecimal("150"), "CASH", "RCPT-1", "test", false);
		assertEquals(PaymentStatus.PAID, r.getPaymentStatus());

	}

	@Test
	void testPaymentAfterExtension() {
		BigDecimal paid = new BigDecimal("200");
		Reservation reservation = reservation(ReservationStatus.CONFIRMED, paid);
		when(reservations.findById(5L)).thenReturn(Optional.of(reservation));
		manager.recordPayment(5L, paid, "CARD", "TX-1", "test", false);
		assertEquals(PaymentStatus.PAID, reservation.getPaymentStatus());

		Stay longerStay = new Stay(1L, reservation.getCheckInDate(), reservation.getCheckOutDate().plusDays(1),
				1, 0, new Extras(false, false, false), null);
		manager.updateReservation(5L, new Booking(longerStay, null, "DIRECT", "test"), false);

		assertTrue(reservation.getTotalAmount().compareTo(paid) > 0);
		assertEquals(paid, reservation.getPaidAmount());
		assertEquals(PaymentStatus.PARTIALLY_PAID, reservation.getPaymentStatus());
	}

	@Test
	void testCancellationWithoutRefund() {
		BigDecimal paid = new BigDecimal("200");
		Reservation reservation = reservation(ReservationStatus.CONFIRMED, paid);
		reservation.setPaidAmount(paid);
		reservation.setPaymentStatus(PaymentStatus.PAID);
		when(reservations.findById(5L)).thenReturn(Optional.of(reservation));

		manager.cancelReservation(5L, "changed plans", true, false, "test", true);

		verify(payments, never()).save(any());
		assertEquals(paid, reservation.getPaidAmount());
		ArgumentCaptor<HotelEvent> event = ArgumentCaptor.forClass(HotelEvent.class);
		verify(events).save(event.capture());
		String message = manager.outbox().get(0);
		String details = event.getValue().getDetails();
		assertAll(
				() -> assertTrue(message.matches(".*refund EUR 0([.]0+)?"), message),
				() -> assertTrue(details.matches(".*refund=0([.]0+)?"), details));
	}

	@Test
	void testNegativeChildrenAtCheckIn() {
		Reservation reservation = reservation(ReservationStatus.CONFIRMED, new BigDecimal("200"));
		reservation.setCheckInDate(LocalDate.now());
		when(reservations.findById(5L)).thenReturn(Optional.of(reservation));

		assertThrows(IllegalArgumentException.class,
				() -> manager.checkIn(5L, 2, -1, "AA12345", true, null, "test", false));
		assertEquals(ReservationStatus.CONFIRMED, reservation.getStatus());
		verify(reservations, never()).save(any());
	}

	@Test
	void testCancellationAfterCheckIn() {
		Reservation r = reservation(ReservationStatus.CHECKED_IN, new BigDecimal("200"));
		when(reservations.findById(5L)).thenReturn(Optional.of(r));
		assertThrows(IllegalStateException.class,
				() -> manager.cancelReservation(5L, "changed plans", false, true, "test", false));

	}

	@Test
	void testShortCancellationReason() {
		Reservation r = reservation(ReservationStatus.CONFIRMED, new BigDecimal("200"));
		when(reservations.findById(5L)).thenReturn(Optional.of(r));
		assertThrows(IllegalArgumentException.class,
				() -> manager.cancelReservation(5L, "no", false, true, "test", false));

	}

	@Test
	void testCheckoutChargesAndPoints() {
		Reservation r = reservation(ReservationStatus.CHECKED_IN, new BigDecimal("200"));
		r.setPaidAmount(new BigDecimal("200"));
		r.setPaymentStatus(PaymentStatus.PAID);
		when(reservations.findById(5L)).thenReturn(Optional.of(r));
		manager.checkOut(5L, new BigDecimal("10"), BigDecimal.ZERO, new BigDecimal("5"), "CARD", "OUT-1", "test",
				false);
		assertEquals(new BigDecimal("215"), r.getTotalAmount());
		assertEquals(ReservationStatus.CHECKED_OUT, r.getStatus());
		assertEquals(1, guest.getStays());
		assertEquals(21, guest.getLoyaltyPoints());

	}

	@Test
	void testInvalidReportDates() {
		assertThrows(IllegalArgumentException.class, () -> manager.managementReport(LocalDate.of(2027, 2, 2),
				LocalDate.of(2027, 2, 1), false, true, "TEXT"));

	}

	@Test
	void testRoomAvailabilityOnUpdate() {
		Reservation current = reservation(ReservationStatus.PENDING, BigDecimal.ZERO);
		ReflectionTestUtils.setField(current, "id", 1L);
		when(reservations.findById(1L)).thenReturn(Optional.of(current));
		LocalDate from = current.getCheckInDate();
		LocalDate to = current.getCheckOutDate();
		when(reservations.overlapping(1L, from, to)).thenReturn(List.of(current));

		Stay stay = new Stay(1L, from, to, 1, 0,
				new Extras(false, false, false), null);
		assertSame(current, manager.updateReservation(1L, new Booking(stay,
				null, "DIRECT", "test"), false));

		assertEquals(PaymentStatus.UNPAID, current.getPaymentStatus());

		Reservation other = new Reservation();
		ReflectionTestUtils.setField(other, "id", 2L);
		when(reservations.overlapping(1L, from, to)).thenReturn(List.of(current, other));
		IllegalStateException error = assertThrows(IllegalStateException.class, () -> manager.updateReservation(1L, new Booking(stay,
				null, "DIRECT", "test"), false));
		assertEquals("Room is not available for these dates", error.getMessage());
	}

	@Test
	void testUnchangedGuestEmail() {
		ReflectionTestUtils.setField(guest, "id", 1L);
		when(guests.findByEmailIgnoreCase("Maria@example.com")).thenReturn(Optional.of(guest));

		Guest updated = manager.updateGuest(1L, "Maria", "Doe", "Maria@example.com", null, "Greece",
				null, false, "test", false);
		assertEquals("maria@example.com", updated.getEmail());
	}

	@Test
	void testDuplicateGuestEmail() {
		Guest other = new Guest();
		ReflectionTestUtils.setField(other, "id", 2L);
		String email = "other@example.com";
		when(guests.findByEmailIgnoreCase(email)).thenReturn(Optional.of(other));

		IllegalArgumentException createError = assertThrows(IllegalArgumentException.class,
				() -> manager.createGuest("Maria", "Doe", email, null, "Greece", null, false, "test", false));
		IllegalArgumentException updateError = assertThrows(IllegalArgumentException.class,
				() -> manager.updateGuest(1L, "Maria", "Doe", email, null, "Greece", null, false, "test", false));
		assertEquals("Email already registered", createError.getMessage());
		assertEquals("Email already registered", updateError.getMessage());
		verify(guests, never()).save(any());
	}

	private Reservation reservation(ReservationStatus status, BigDecimal total) {
		Reservation r = new Reservation();
		r.setGuest(guest);
		r.setRoom(room);
		r.setCode("RSV-X");
		r.setStatus(status);
		r.setPaymentStatus(PaymentStatus.UNPAID);
		r.setPaidAmount(BigDecimal.ZERO);
		r.setTotalAmount(total);
		r.setRoomAmount(total);
		r.setCheckInDate(LocalDate.now().plusDays(10));
		r.setCheckOutDate(LocalDate.now().plusDays(12));
		return r;

	}

}
