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

	BigDecimal quoteReservation(Stay stay, boolean vip) {
		if (stay.roomId() == null)
			throw new IllegalArgumentException("Room is required");

		if (stay.checkIn() == null || stay.checkOut() == null || !stay.checkOut().isAfter(stay.checkIn()))
			throw new IllegalArgumentException("Check-out must be after check-in");

		Room room = rooms.findById(stay.roomId()).orElseThrow(() -> new IllegalArgumentException("Room not found"));

		if (stay.adults() < 1 || stay.adults() + stay.children() > room.getCapacity())
			throw new IllegalArgumentException("Guest count exceeds room capacity");

		return calculate(room, stay, vip).total();
	}

	record Price(BigDecimal roomAmount, BigDecimal extras, BigDecimal discount, BigDecimal total) {}

	Price calculate(Room room, Stay stay, boolean vip) {
		long nights = Duration.between(stay.checkIn().atStartOfDay(), stay.checkOut().atStartOfDay()).toDays();
		BigDecimal roomAmount = BigDecimal.ZERO;

		for (int i = 0; i < nights; i++) {
			LocalDate day = stay.checkIn().plusDays(i);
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
		if (stay.extras().breakfast())
			extras = extras.add(new BigDecimal(12 * (stay.adults() + stay.children()) * nights));
		if (stay.extras().parking())
			extras = extras.add(new BigDecimal(8 * nights));
		if (stay.extras().airportTransfer())
			extras = extras.add(new BigDecimal("45"));

		BigDecimal subtotal = roomAmount.add(extras);
		BigDecimal discount = BigDecimal.ZERO;
		if (vip)
			discount = discount.add(subtotal.multiply(new BigDecimal("0.10")));
		if ("SUMMER10".equalsIgnoreCase(stay.promoCode()))
			discount = discount.add(roomAmount.multiply(new BigDecimal("0.10")));
		if (nights >= 7)
			discount = discount.add(roomAmount.multiply(new BigDecimal("0.07")));

		BigDecimal total = subtotal.subtract(discount).setScale(2, RoundingMode.HALF_UP);
		return new Price(roomAmount.setScale(2, RoundingMode.HALF_UP), extras,
				discount.setScale(2, RoundingMode.HALF_UP), total);
	}
}
