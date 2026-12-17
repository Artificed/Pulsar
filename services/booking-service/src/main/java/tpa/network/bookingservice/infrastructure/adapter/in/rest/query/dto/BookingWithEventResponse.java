package tpa.network.bookingservice.infrastructure.adapter.in.rest.query.dto;

import java.time.OffsetDateTime;

public record BookingWithEventResponse(
        String id,
        String userId,
        String eventId,
        int quantity,
        String eventTitle,
        String eventDescription,
        String eventImageUrl,
        OffsetDateTime eventDatetime,
        int eventDurationMinutes,
        String eventLocation,
        double eventPrice,
        int eventCapacity,
        int eventSeatsAvailable
) { }
