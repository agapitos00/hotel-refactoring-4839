package gr.uoi.cse.hotel.web;

import gr.uoi.cse.hotel.service.HotelManager;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class HousekeepingController {

	private final HotelManager manager;

	public HousekeepingController(HotelManager manager) {
		this.manager = manager;
	}

	@PostMapping("/rooms/{id}/clean")
	public String clean(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean inspected,
			@RequestParam(defaultValue = "housekeeping") String employee, RedirectAttributes f) {
		try {
			manager.markRoomClean(id, inspected, employee);
			f.addFlashAttribute("message", "Room marked clean");

		} catch (RuntimeException e) {
			f.addFlashAttribute("error", e.getMessage());

		}
		return "redirect:/";

	}
}
