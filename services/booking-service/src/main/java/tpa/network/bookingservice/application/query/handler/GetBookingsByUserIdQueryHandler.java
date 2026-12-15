package tpa.network.bookingservice.application.query.handler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tpa.network.bookingservice.domain.exception.ServiceUnavailableException;
import tpa.network.bookingservice.domain.port.in.query.GetBookingsByUserIdQuery;
import tpa.network.bookingservice.domain.port.out.grpc.EventServicePort;
import tpa.network.bookingservice.domain.port.out.query.BookingQueryRepositoryPort;
import tpa.network.bookingservice.domain.readmodel.BookingReadModel;
import tpa.network.bookingservice.domain.readmodel.BookingWithEventReadModel;
import tpa.network.bookingservice.domain.readmodel.EventReadModel;

import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class GetBookingsByUserIdQueryHandler implements GetBookingsByUserIdQuery {
    private static final ZoneId VENUE_ZONE = ZoneId.of("Asia/Jakarta");

    private final BookingQueryRepositoryPort queryRepository;
    private final EventServicePort eventServicePort;

    @Override
    public List<BookingWithEventReadModel> execute(String userId) {
        log.info("Executing GetBookingsByUserIdQuery for userId: {}", userId);
        var bookings = queryRepository.findByUserId(userId);
        var events = findEvents(bookings);

        var result = bookings.stream()
                .map(booking -> events.containsKey(booking.eventId())
                        ? withEvent(booking, events.get(booking.eventId()))
                        : withoutEvent(booking))
                .toList();

        log.info("Successfully retrieved {} bookings with event details for userId: {}", result.size(), userId);
        return result;
    }

    private Map<String, EventReadModel> findEvents(List<BookingReadModel> bookings) {
        var events = new HashMap<String, EventReadModel>();
        try {
            for (var eventId : bookings.stream().map(BookingReadModel::eventId).distinct().toList()) {
                eventServicePort.getEventById(eventId).ifPresent(event -> events.put(eventId, event));
            }
        } catch (ServiceUnavailableException e) {
            log.warn("Showing bookings without some of their events: {}", e.getMessage());
        }
        return events;
    }

    private static BookingWithEventReadModel withEvent(BookingReadModel booking, EventReadModel event) {
        return new BookingWithEventReadModel(
                booking.id(),
                booking.userId(),
                booking.eventId(),
                booking.quantity(),
                event.title(),
                event.description(),
                event.imageUrl(),
                event.datetime().atZone(VENUE_ZONE).toOffsetDateTime(),
                event.durationMinutes(),
                event.location(),
                event.price(),
                event.capacity(),
                event.seatsAvailable()
        );
    }

    private static BookingWithEventReadModel withoutEvent(BookingReadModel booking) {
        return new BookingWithEventReadModel(
                booking.id(),
                booking.userId(),
                booking.eventId(),
                booking.quantity(),
                "Event Unavailable",
                "",
                "",
                null,
                0,
                "",
                0.0,
                0,
                0
        );
    }
}
