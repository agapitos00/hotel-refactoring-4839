package gr.uoi.cse.hotel.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "hotel_events")
public class HotelEvent {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	private String entityType;
	private Long entityId;
	private String action;
	private String actor;
	@Column(length = 2000)
	private String details;
	private LocalDateTime occurredAt;

	public HotelEvent() {

	}

	public HotelEvent(String entityType, Long entityId, String action, String actor, String details, LocalDateTime occurredAt) {
		this.entityType = entityType;
		this.entityId = entityId;
		this.action = action;
		this.actor = actor;
		this.details = details;
		this.occurredAt = occurredAt;
	}

	public Long getId() {
		return id;

	}

	public String getEntityType() {
		return entityType;

	}

	public Long getEntityId() {
		return entityId;

	}

	public String getAction() {
		return action;

	}

	public String getActor() {
		return actor;

	}

	public String getDetails() {
		return details;

	}

	public LocalDateTime getOccurredAt() {
		return occurredAt;

	}

}
