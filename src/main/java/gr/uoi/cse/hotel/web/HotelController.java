package gr.uoi.cse.hotel.web;

import gr.uoi.cse.hotel.service.HotelManager;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class HotelController {

	private final HotelManager manager;

	public HotelController(HotelManager manager) {
		this.manager = manager;
	}

	@GetMapping("/")
	public String dashboard(Model m) {
		m.addAttribute("reservations", manager.allReservations());
		m.addAttribute("rooms", manager.allRooms());
		m.addAttribute("guests", manager.allGuests());
		return "dashboard";

	}
}
