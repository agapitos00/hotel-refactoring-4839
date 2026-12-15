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
		if (stay.getRoomId() == null)
			throw new IllegalArgumentException("Room is required");

		if (stay.getCheckIn() == null || stay.getCheckOut() == null || !stay.getCheckOut().isAfter(stay.getCheckIn()))
			throw new IllegalArgumentException("Check-out must be after check-in");

		Room room = rooms.findById(stay.getRoomId()).orElseThrow(() -> new IllegalArgumentException("Room not found"));

		if (stay.getAdults() < 1 || stay.getAdults() + stay.getChildren() > room.getCapacity())
			throw new IllegalArgumentException("Guest count exceeds room capacity");

		return calculate(room, stay, vip).getTotal();
	}

	static final class Price {
		private final BigDecimal roomAmount;
		private final BigDecimal extras;
		private final BigDecimal discount;
		private final BigDecimal total;

		Price(BigDecimal roomAmount, BigDecimal extras, BigDecimal discount, BigDecimal total) {
			this.roomAmount = roomAmount;
			this.extras = extras;
			this.discount = discount;
			this.total = total;
		}

		public BigDecimal getRoomAmount() {
			return roomAmount;
		}

		public BigDecimal getExtras() {
			return extras;
		}

		public BigDecimal getDiscount() {
			return discount;
		}

		public BigDecimal getTotal() {
			return total;
		}
	}

	Price calculate(Room room, Stay stay, boolean vip) {
		long nights = Duration.between(stay.getCheckIn().atStartOfDay(), stay.getCheckOut().atStartOfDay()).toDays();
		BigDecimal roomAmount = BigDecimal.ZERO;

		for (int i = 0; i < nights; i++) {
			LocalDate day = stay.getCheckIn().plusDays(i);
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
		if (stay.getExtras().isBreakfast())
			extras = extras.add(new BigDecimal(12 * (stay.getAdults() + stay.getChildren()) * nights));
		if (stay.getExtras().isParking())
			extras = extras.add(new BigDecimal(8 * nights));
		if (stay.getExtras().isAirportTransfer())
			extras = extras.add(new BigDecimal("45"));

		BigDecimal subtotal = roomAmount.add(extras);
		BigDecimal discount = BigDecimal.ZERO;
		if (vip)
			discount = discount.add(subtotal.multiply(new BigDecimal("0.10")));
		if ("SUMMER10".equalsIgnoreCase(stay.getPromoCode()))
			discount = discount.add(roomAmount.multiply(new BigDecimal("0.10")));
		if (nights >= 7)
			discount = discount.add(roomAmount.multiply(new BigDecimal("0.07")));

		BigDecimal total = subtotal.subtract(discount).setScale(2, RoundingMode.HALF_UP);
		return new Price(roomAmount.setScale(2, RoundingMode.HALF_UP), extras,
				discount.setScale(2, RoundingMode.HALF_UP), total);
	}
}
