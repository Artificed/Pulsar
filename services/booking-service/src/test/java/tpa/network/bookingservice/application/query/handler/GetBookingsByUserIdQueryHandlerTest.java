package tpa.network.bookingservice.application.query.handler;

import org.junit.jupiter.api.Test;
import tpa.network.bookingservice.domain.exception.ServiceUnavailableException;
import tpa.network.bookingservice.domain.port.out.grpc.EventServicePort;
import tpa.network.bookingservice.domain.port.out.query.BookingQueryRepositoryPort;
import tpa.network.bookingservice.domain.readmodel.BookingReadModel;
import tpa.network.bookingservice.domain.readmodel.BookingWithEventReadModel;
import tpa.network.bookingservice.domain.readmodel.EventReadModel;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GetBookingsByUserIdQueryHandlerTest {

    private final BookingQueryRepositoryPort bookings = mock();
    private final EventServicePort events = mock();
    private final GetBookingsByUserIdQueryHandler handler = new GetBookingsByUserIdQueryHandler(bookings, events);

    @Test
    void stillListsBookingsWhileEventServiceIsDown() {
        when(bookings.findByUserId("alice")).thenReturn(List.of(new BookingReadModel("1", "alice", "event", 2)));
        when(events.getEventById("event")).thenThrow(new ServiceUnavailableException("event-service", null));

        assertThat(handler.execute("alice")).singleElement().satisfies(booking -> {
            assertThat(booking.id()).isEqualTo("1");
            assertThat(booking.eventTitle()).isEqualTo("Event Unavailable");
        });
    }

    @Test
    void asksForEveryEventOnce() {
        when(bookings.findByUserId("alice")).thenReturn(List.of(
                new BookingReadModel("1", "alice", "event", 2),
                new BookingReadModel("2", "alice", "event", 1)
        ));
        when(events.getEventById("event")).thenReturn(Optional.of(
                new EventReadModel("event", "Title", "", "", Instant.now(), 60, "", 0, 100, 50)
        ));

        assertThat(handler.execute("alice")).extracting(BookingWithEventReadModel::eventTitle).containsExactly("Title", "Title");

        verify(events).getEventById("event");
    }

    @Test
    void showsTheTimeAtTheVenue() {
        when(bookings.findByUserId("alice")).thenReturn(List.of(new BookingReadModel("1", "alice", "event", 2)));
        when(events.getEventById("event")).thenReturn(Optional.of(
                new EventReadModel("event", "Title", "", "", Instant.parse("2026-12-19T12:00:00Z"), 60, "", 0, 100, 50)
        ));

        assertThat(handler.execute("alice")).singleElement()
                .satisfies(booking -> assertThat(booking.eventDatetime()).hasToString("2026-12-19T19:00+07:00"));
    }

    @Test
    void stopsAskingOnceEventServiceIsDown() {
        when(bookings.findByUserId("alice")).thenReturn(List.of(
                new BookingReadModel("1", "alice", "event1", 2),
                new BookingReadModel("2", "alice", "event2", 1)
        ));
        when(events.getEventById(any())).thenThrow(new ServiceUnavailableException("event-service", null));

        assertThat(handler.execute("alice")).hasSize(2);

        verify(events).getEventById(any());
    }
}
