package tpa.network.bookingservice.domain.readmodel;

import java.time.OffsetDateTime;

public record BookingWithEventReadModel(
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
