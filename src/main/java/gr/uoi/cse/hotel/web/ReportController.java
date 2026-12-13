package gr.uoi.cse.hotel.web;

import gr.uoi.cse.hotel.service.HotelManager;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;

@Controller
public class ReportController {

	private final HotelManager manager;

	public ReportController(HotelManager manager) {
		this.manager = manager;
	}

	@GetMapping("/reports")
	public String reports() {
		return "reports";

	}

	@GetMapping("/reports/export")
	public ResponseEntity<String> report(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(defaultValue = "false") boolean includeCancelled,
			@RequestParam(defaultValue = "true") boolean details, @RequestParam(defaultValue = "TEXT") String format) {
		String data = manager.managementReport(from, to, includeCancelled, details, format);

		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_DISPOSITION,
						"attachment;filename=hotel-report." + ("CSV".equalsIgnoreCase(format) ? "csv" : "txt"))
				.contentType(MediaType.TEXT_PLAIN).body(data);

	}
}
