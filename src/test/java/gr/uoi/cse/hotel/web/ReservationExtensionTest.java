package gr.uoi.cse.hotel.web;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.repository.ReservationRepository;
import gr.uoi.cse.hotel.service.HotelManager;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ReservationExtensionTest {
	@Autowired MockMvc mvc;
	@Autowired HotelManager manager;
	@Autowired ReservationRepository reservations;

	@Test
	void testExtensionPaymentStatusOnPage() throws Exception {
		LocalDate arrival = LocalDate.now().plusYears(1).withMonth(2).withDayOfMonth(1)
				.with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
		Stay stay = new Stay(1L, arrival, arrival.plusDays(2), 1, 0, new Extras(false, false, false), null);
		BigDecimal paid = manager.quoteReservation(stay, false);
		Reservation original = manager.createReservation(2L, new Booking(stay, null, "DIRECT", "test"),
				paid, "CARD", false);
		Long id = original.getId();
		assertEquals(PaymentStatus.PAID, reservations.findById(id).orElseThrow().getPaymentStatus());

		mvc.perform(post("/reservations/{id}", id).param("roomId", "1").param("source", "DIRECT")
				.param("adults", "1").param("checkIn", arrival.toString())
				.param("checkOut", arrival.plusDays(3).toString()))
				.andExpect(redirectedUrl("/reservations/" + id));

		Reservation saved = reservations.findById(id).orElseThrow();
		assertEquals(paid, saved.getPaidAmount());
		assertEquals(new BigDecimal("130.00"), saved.getPaidAmount());
		assertEquals(new BigDecimal("195.00"), saved.getTotalAmount());
		assertEquals(PaymentStatus.PARTIALLY_PAID, saved.getPaymentStatus());
		assertEquals(ReservationStatus.CONFIRMED, saved.getStatus());
		mvc.perform(get("/reservations/{id}", id)).andExpect(status().isOk())
				.andExpect(view().name("reservation-detail"))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("CONFIRMED")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("PARTIALLY PAID")))
				.andExpect(content().string(org.hamcrest.Matchers.containsString("€65.00")));
	}
}
