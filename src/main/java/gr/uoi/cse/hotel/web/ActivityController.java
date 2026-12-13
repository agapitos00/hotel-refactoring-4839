package gr.uoi.cse.hotel.web;

import gr.uoi.cse.hotel.service.HotelManager;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
public class ActivityController {

	private final HotelManager manager;

	public ActivityController(HotelManager manager) {
		this.manager = manager;
	}

	@GetMapping("/events")
	public String events(Model m) {
		m.addAttribute("events", manager.events());
		return "events";

	}

	@GetMapping("/outbox")
	public String outbox(Model m) {
		m.addAttribute("messages", manager.outbox());
		return "outbox";

	}

	@PostMapping("/outbox/clear")
	public String clear() {
		manager.clearOutbox();
		return "redirect:/outbox";

	}
}
