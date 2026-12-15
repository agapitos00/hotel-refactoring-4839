package gr.uoi.cse.hotel.web;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.service.HotelManager;
import java.math.BigDecimal;
import java.util.Optional;
import gr.uoi.cse.hotel.repository.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import org.springframework.web.servlet.view.InternalResourceView;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ReservationControllerTest {
	private final RoomRepository rooms = mock(RoomRepository.class);
	private final GuestRepository guests = mock(GuestRepository.class);
	private final ReservationRepository reservations = mock(ReservationRepository.class);
	private final HotelManager manager = new HotelManager(rooms, guests, reservations,
			mock(PaymentRepository.class), mock(EventRepository.class));
	private final Room room = new Room("102", RoomType.DOUBLE, 2, new BigDecimal("100"));
	private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new ReservationController(manager))
			.setViewResolvers((name, locale) -> new InternalResourceView("/views/" + name))
			.build();

	@Test
	void createKeepsDefaultsAndReadsAirportTransfer() throws Exception {
		when(rooms.findById(2L)).thenReturn(Optional.of(room));
		when(guests.findById(1L)).thenReturn(Optional.of(new Guest()));
		when(reservations.save(any())).thenAnswer(call -> call.getArgument(0));

		mvc.perform(post("/reservations").param("guestId", "1").param("roomId", "2")
				.param("checkIn", "2028-03-01").param("checkOut", "2028-03-03")
				.param("adults", "2").param("airportTransfer", "on").param("source", "DIRECT"))
				.andExpect(flash().attributeExists("message"));
		verify(reservations).save(argThat(r -> r.isAirportTransfer() && r.getChildren() == 0
				&& r.getStatus() == ReservationStatus.PENDING));
		assertEquals(1, manager.outbox().size());
	}

	@Test
	void editRequiresAdults() throws Exception {
		mvc.perform(post("/reservations/3").param("roomId", "2").param("source", "DIRECT")
				.param("checkIn", "2028-03-01").param("checkOut", "2028-03-03"))
				.andExpect(status().isBadRequest());
		verifyNoInteractions(reservations);
	}

	@Test
	void quoteDefaultsToOneAdultAndReadsTransfer() throws Exception {
		when(rooms.findById(2L)).thenReturn(Optional.of(room));
		mvc.perform(get("/quote").param("roomId", "2").param("transfer", "true")
				.param("checkIn", "2028-02-01").param("checkOut", "2028-02-02"))
				.andExpect(model().attribute("quote", new BigDecimal("145.00")));
	}
}
