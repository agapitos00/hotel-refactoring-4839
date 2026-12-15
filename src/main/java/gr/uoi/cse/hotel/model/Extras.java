package gr.uoi.cse.hotel.model;

public final class Extras {
	private final boolean breakfast;
	private final boolean parking;
	private final boolean airportTransfer;

	public Extras(boolean breakfast, boolean parking, boolean airportTransfer) {
		this.breakfast = breakfast;
		this.parking = parking;
		this.airportTransfer = airportTransfer;
	}

	public boolean isBreakfast() {
		return breakfast;
	}

	public boolean isParking() {
		return parking;
	}

	public boolean isAirportTransfer() {
		return airportTransfer;
	}
}
