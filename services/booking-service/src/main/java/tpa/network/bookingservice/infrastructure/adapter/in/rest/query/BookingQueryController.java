package tpa.network.bookingservice.infrastructure.adapter.in.rest.query;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tpa.network.bookingservice.domain.port.in.query.GetBookingByIdQuery;
import tpa.network.bookingservice.domain.port.in.query.GetBookingsByUserIdQuery;
import tpa.network.bookingservice.infrastructure.adapter.in.rest.query.dto.BookingResponse;
import tpa.network.bookingservice.infrastructure.adapter.in.rest.query.dto.BookingWithEventResponse;

import java.security.Principal;
import java.util.List;

@Slf4j
@RestController
@RequestMapping("/bookings")
@RequiredArgsConstructor
public class BookingQueryController {

    private final GetBookingByIdQuery getBookingByIdQuery;
    private final GetBookingsByUserIdQuery getBookingsByUserIdQuery;

    @GetMapping("/{id}")
    public ResponseEntity<BookingResponse> getBookingById(Principal user, @PathVariable String id) {
        log.info("REST API - Received request to get booking by id: {}", id);
        return getBookingByIdQuery.execute(id, user.getName())
                .map(b -> new BookingResponse(b.id(), b.userId(), b.eventId(), b.quantity()))
                .map(response -> {
                    log.info("REST API - Found booking with id: {}", id);
                    return ResponseEntity.ok(response);
                })
                .orElseGet(() -> {
                    log.warn("REST API - Booking not found with id: {}", id);
                    return ResponseEntity.notFound().build();
                });
    }

    @GetMapping
    public ResponseEntity<List<BookingWithEventResponse>> getBookings(Principal user) {
        var userId = user.getName();
        log.info("REST API - Received request to get bookings for userId: {}", userId);
        var bookings = getBookingsByUserIdQuery.execute(userId);
        var response = bookings.stream()
                .map(b -> new BookingWithEventResponse(
                        b.id(),
                        b.userId(),
                        b.eventId(),
                        b.quantity(),
                        b.eventTitle(),
                        b.eventDescription(),
                        b.eventImageUrl(),
                        b.eventDatetime(),
                        b.eventDurationMinutes(),
                        b.eventLocation(),
                        b.eventPrice(),
                        b.eventCapacity(),
                        b.eventSeatsAvailable()
                ))
                .toList();
        log.info("REST API - Found {} bookings for userId: {}", response.size(), userId);
        return ResponseEntity.ok(response);
    }
}
