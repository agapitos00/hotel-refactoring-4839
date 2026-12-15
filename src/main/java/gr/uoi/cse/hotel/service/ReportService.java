package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.repository.*;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;

class ReportService {
	private final ReservationRepository reservations;
	private final EventRepository events;

	ReportService(ReservationRepository reservations, EventRepository events) {
		this.reservations = reservations;
		this.events = events;
	}

	String managementReport(LocalDate from, LocalDate to, boolean includeCancelled, boolean details,
			String format) {
		if (from == null || to == null || to.isBefore(from))
			throw new IllegalArgumentException("Invalid report dates");
		List<Reservation> filteredReservations = reservations.findAllByOrderByCheckInDateDesc().stream()
				.filter(r -> !r.getCheckInDate().isBefore(from) && !r.getCheckInDate().isAfter(to))
				.filter(r -> includeCancelled || r.getStatus() != ReservationStatus.CANCELLED).toList();
		BigDecimal revenue = filteredReservations.stream().filter(r -> r.getStatus() != ReservationStatus.CANCELLED)
				.map(Reservation::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
		long nights = filteredReservations.stream().mapToLong(
				r -> Duration.between(r.getCheckInDate().atStartOfDay(), r.getCheckOutDate().atStartOfDay()).toDays())
				.sum();
		StringBuilder report = new StringBuilder();
		if ("CSV".equalsIgnoreCase(format)) {
			report.append("code,guest,room,arrival,status,total\n");
			for (Reservation reservation : filteredReservations)
				report.append(reservation.getCode()).append(',').append(reservation.getGuest().getFullName()).append(',')
						.append(reservation.getRoom().getNumber()).append(',').append(reservation.getCheckInDate()).append(',')
						.append(reservation.getStatus()).append(',').append(reservation.getTotalAmount()).append('\n');

		} else {
			report.append("HOTEL MANAGEMENT REPORT\nPeriod: ").append(from).append(" - ").append(to)
					.append("\nReservations: ").append(filteredReservations.size()).append("\nRoom nights: ").append(nights)
					.append("\nRevenue: EUR ").append(revenue).append('\n');
			if (details)
				for (Reservation reservation : filteredReservations)
					report.append(reservation.getCode()).append(" | ").append(reservation.getGuest().getFullName()).append(" | room ")
							.append(reservation.getRoom().getNumber()).append(" | ").append(reservation.getStatus()).append(" | EUR ")
							.append(reservation.getTotalAmount()).append('\n');

		}
		events.save(new HotelEvent("REPORT", null, "GENERATED", "manager",
				"period=" + from + "/" + to + ", rows=" + filteredReservations.size(), LocalDateTime.now()));
		return report.toString();
	}
}
