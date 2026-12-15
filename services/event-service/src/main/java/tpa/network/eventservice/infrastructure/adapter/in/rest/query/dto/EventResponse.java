package tpa.network.eventservice.infrastructure.adapter.in.rest.query.dto;

import java.time.OffsetDateTime;

public record EventResponse(
        String id,
        String title,
        String description,
        String imageUrl,
        OffsetDateTime datetime,
        int durationMinutes,
        String location,
        double price,
        int capacity,
        int seatsAvailable
) {
}
