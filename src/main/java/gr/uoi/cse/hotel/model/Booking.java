package gr.uoi.cse.hotel.model;

public record Booking(Stay stay, String specialRequests, String source, String actor) {
}
