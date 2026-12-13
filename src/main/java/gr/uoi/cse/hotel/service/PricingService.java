package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.repository.*;

import java.math.*;
import java.time.*;

class PricingService {
	private final RoomRepository rooms;

	PricingService(RoomRepository rooms) {
		this.rooms = rooms;
	}

	BigDecimal quoteReservation(Long roomId, LocalDate checkIn, LocalDate checkOut, int adults, int children,
			boolean breakfast, boolean parking, boolean transfer, String promoCode, boolean vip) {

		if (roomId == null)
			throw new IllegalArgumentException("Room is required");

		if (checkIn == null || checkOut == null || !checkOut.isAfter(checkIn))
			throw new IllegalArgumentException("Check-out must be after check-in");

		Room room = rooms.findById(roomId).orElseThrow(() -> new IllegalArgumentException("Room not found"));

		if (adults < 1 || adults + children > room.getCapacity())
			throw new IllegalArgumentException("Guest count exceeds room capacity");

		return calculate(room, checkIn, checkOut, adults, children, breakfast, parking, transfer, promoCode, vip).total();
	}

	record Price(BigDecimal roomAmount, BigDecimal extras, BigDecimal discount, BigDecimal total) {}

	Price calculate(Room room, LocalDate checkIn, LocalDate checkOut, int adults, int children,
			boolean breakfast, boolean parking, boolean transfer, String promoCode, boolean vip) {
		long nights = Duration.between(checkIn.atStartOfDay(), checkOut.atStartOfDay()).toDays();
		BigDecimal roomAmount = BigDecimal.ZERO;

		for (int i = 0; i < nights; i++) {
			LocalDate day = checkIn.plusDays(i);
			BigDecimal rate = room.getBasePrice();
			int month = day.getMonthValue();
			if (month == 7 || month == 8)
				rate = rate.multiply(new BigDecimal("1.40"));
			else if (month == 6 || month == 9)
				rate = rate.multiply(new BigDecimal("1.20"));
			if (day.getDayOfWeek() == DayOfWeek.FRIDAY || day.getDayOfWeek() == DayOfWeek.SATURDAY)
				rate = rate.multiply(new BigDecimal("1.15"));
			roomAmount = roomAmount.add(rate);

		}

		BigDecimal extras = BigDecimal.ZERO;
		if (breakfast)
			extras = extras.add(new BigDecimal(12 * (adults + children) * nights));
		if (parking)
			extras = extras.add(new BigDecimal(8 * nights));
		if (transfer)
			extras = extras.add(new BigDecimal("45"));

		BigDecimal subtotal = roomAmount.add(extras);
		BigDecimal discount = BigDecimal.ZERO;
		if (vip)
			discount = discount.add(subtotal.multiply(new BigDecimal("0.10")));
		if ("SUMMER10".equalsIgnoreCase(promoCode))
			discount = discount.add(roomAmount.multiply(new BigDecimal("0.10")));
		if (nights >= 7)
			discount = discount.add(roomAmount.multiply(new BigDecimal("0.07")));

		BigDecimal total = subtotal.subtract(discount).setScale(2, RoundingMode.HALF_UP);
		return new Price(roomAmount.setScale(2, RoundingMode.HALF_UP), extras,
				discount.setScale(2, RoundingMode.HALF_UP), total);
	}
}
