package tpa.network.bookingservice.application.command.handler;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessResourceFailureException;
import tpa.network.bookingservice.domain.exception.InsufficientSeatsException;
import tpa.network.bookingservice.domain.exception.InvalidQuantityException;
import tpa.network.bookingservice.domain.exception.ServiceUnavailableException;
import tpa.network.bookingservice.domain.port.in.command.CreateBookingCommand.CreateBookingRequest;
import tpa.network.bookingservice.domain.port.out.command.BookingCommandRepositoryPort;
import tpa.network.bookingservice.domain.port.out.grpc.EventServicePort;
import tpa.network.bookingservice.domain.port.out.grpc.EventServicePort.UpdateSeatsResult;
import tpa.network.bookingservice.domain.port.out.grpc.UserServicePort;
import tpa.network.bookingservice.domain.readmodel.EventReadModel;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CreateBookingCommandHandlerTest {

    private static final CreateBookingRequest TWO_SEATS = new CreateBookingRequest("alice", "event", 2);

    private final BookingCommandRepositoryPort bookings = mock();
    private final UserServicePort users = mock();
    private final EventServicePort events = mock();
    private final CreateBookingCommandHandler handler = new CreateBookingCommandHandler(bookings, users, events);

    @BeforeEach
    void setUp() {
        var event = new EventReadModel("event", "Title", "", "", Instant.now().plus(Duration.ofDays(1)), 60, "", 0, 100, 50);
        when(users.existsById("alice")).thenReturn(true);
        when(events.getEventById("event")).thenReturn(Optional.of(event));
        when(events.updateSeats(any(), any(), anyInt())).thenReturn(new UpdateSeatsResult(true, 48, ""));
    }

    @Test
    void reservesSeatsUnderTheBookingsId() {
        var id = handler.execute(TWO_SEATS);

        verify(events).updateSeats("event", id.getValue(), 2);
        verify(events, never()).updateSeats(any(), any(), eq(-2));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -100})
    void doesNotTouchSeatsWhenQuantityIsInvalid(int quantity) {
        assertThatThrownBy(() -> handler.execute(new CreateBookingRequest("alice", "event", quantity)))
                .isInstanceOf(InvalidQuantityException.class);

        verify(events, never()).updateSeats(any(), any(), anyInt());
        verify(bookings, never()).insert(any());
    }

    @Test
    void doesNotSaveABookingWithoutSeats() {
        when(events.updateSeats(any(), any(), eq(2))).thenReturn(new UpdateSeatsResult(false, 0, "sold out"));

        assertThatThrownBy(() -> handler.execute(TWO_SEATS)).isInstanceOf(InsufficientSeatsException.class);

        verify(bookings, never()).insert(any());
        verify(events, never()).updateSeats(any(), any(), eq(-2));
    }

    @Test
    void givesTheSeatsBackWhenTheBookingCannotBeSaved() {
        when(bookings.insert(any())).thenThrow(new DataAccessResourceFailureException("database down"));

        assertThatThrownBy(() -> handler.execute(TWO_SEATS)).isInstanceOf(DataAccessResourceFailureException.class);

        verify(events).updateSeats(eq("event"), anyString(), eq(-2));
    }

    @Test
    void givesTheSeatsBackWhenTheAnswerGetsLost() {
        when(events.updateSeats(any(), any(), anyInt())).thenThrow(new ServiceUnavailableException("event-service", null));

        assertThatThrownBy(() -> handler.execute(TWO_SEATS)).isInstanceOf(ServiceUnavailableException.class);

        verify(events).updateSeats(eq("event"), anyString(), eq(-2));
        verify(bookings, never()).insert(any());
    }
}
