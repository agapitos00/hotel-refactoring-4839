package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.repository.*;

import java.time.LocalDateTime;

class HousekeepingService {
	private final RoomRepository rooms;
	private final EventRepository events;

	HousekeepingService(RoomRepository rooms, EventRepository events) {
		this.rooms = rooms;
		this.events = events;
	}

	void markRoomClean(Long id, boolean inspected, String employee) {
		Room room = rooms.findById(id).orElseThrow(() -> new IllegalArgumentException("Room not found"));
		if (!inspected)
			throw new IllegalArgumentException("Room inspection is required");
		room.setClean(true);
		rooms.save(room);
		events.save(new HotelEvent("ROOM", id, "CLEANED", employee, "room=" + room.getNumber(), LocalDateTime.now()));
	}
}
