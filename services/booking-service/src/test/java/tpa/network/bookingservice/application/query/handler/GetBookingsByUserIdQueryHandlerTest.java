package tpa.network.bookingservice.application.query.handler;

import org.junit.jupiter.api.Test;
import tpa.network.bookingservice.domain.exception.ServiceUnavailableException;
import tpa.network.bookingservice.domain.port.out.grpc.EventServicePort;
import tpa.network.bookingservice.domain.port.out.query.BookingQueryRepositoryPort;
import tpa.network.bookingservice.domain.readmodel.BookingReadModel;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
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
}
