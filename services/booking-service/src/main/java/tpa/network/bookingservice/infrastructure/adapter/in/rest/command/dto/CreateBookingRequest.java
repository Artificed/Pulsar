package tpa.network.bookingservice.infrastructure.adapter.in.rest.command.dto;

public record CreateBookingRequest(
        String eventId,
        int quantity
) { }
