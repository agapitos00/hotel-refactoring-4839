package gr.uoi.cse.hotel.model;

import java.time.LocalDate;

public final class Stay {
	private final Long roomId;
	private final LocalDate checkIn;
	private final LocalDate checkOut;
	private final int adults;
	private final int children;
	private final Extras extras;
	private final String promoCode;

	public Stay(Long roomId, LocalDate checkIn, LocalDate checkOut, int adults, int children,
		Extras extras, String promoCode) {
		this.roomId = roomId;
		this.checkIn = checkIn;
		this.checkOut = checkOut;
		this.adults = adults;
		this.children = children;
		this.extras = extras;
		this.promoCode = promoCode;
	}

	public Long getRoomId() {
		return roomId;
	}

	public LocalDate getCheckIn() {
		return checkIn;
	}

	public LocalDate getCheckOut() {
		return checkOut;
	}

	public int getAdults() {
		return adults;
	}

	public int getChildren() {
		return children;
	}

	public Extras getExtras() {
		return extras;
	}

	public String getPromoCode() {
		return promoCode;
	}
}
