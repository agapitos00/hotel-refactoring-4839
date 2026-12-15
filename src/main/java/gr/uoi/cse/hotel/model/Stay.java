package gr.uoi.cse.hotel.model;

import java.time.LocalDate;

public record Stay(Long roomId, LocalDate checkIn, LocalDate checkOut, int adults, int children,
		Extras extras, String promoCode) {
}
