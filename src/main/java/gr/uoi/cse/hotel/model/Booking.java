package gr.uoi.cse.hotel.model;

public final class Booking {
	private final Stay stay;
	private final String specialRequests;
	private final String source;
	private final String actor;

	public Booking(Stay stay, String specialRequests, String source, String actor) {
		this.stay = stay;
		this.specialRequests = specialRequests;
		this.source = source;
		this.actor = actor;
	}

	public Stay getStay() {
		return stay;
	}

	public String getSpecialRequests() {
		return specialRequests;
	}

	public String getSource() {
		return source;
	}

	public String getActor() {
		return actor;
	}
}
