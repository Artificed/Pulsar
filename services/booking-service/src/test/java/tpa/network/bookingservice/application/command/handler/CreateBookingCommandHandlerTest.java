package tpa.network.bookingservice.application.command.handler;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tpa.network.bookingservice.domain.exception.InvalidQuantityException;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CreateBookingCommandHandlerTest {

    private final BookingCommandRepositoryPort bookings = mock();
    private final UserServicePort users = mock();
    private final EventServicePort events = mock();
    private final CreateBookingCommandHandler handler = new CreateBookingCommandHandler(bookings, users, events);

    @ParameterizedTest
    @ValueSource(ints = {0, -100})
    void doesNotTouchSeatsWhenQuantityIsInvalid(int quantity) {
        var event = new EventReadModel("event", "Title", "", "", Instant.now().plus(Duration.ofDays(1)), 60, "", 0, 100, 50);
        when(users.existsById("alice")).thenReturn(true);
        when(events.getEventById("event")).thenReturn(Optional.of(event));
        when(events.updateSeats(any(), anyInt())).thenReturn(new UpdateSeatsResult(true, 150, ""));

        assertThatThrownBy(() -> handler.execute(new CreateBookingRequest("alice", "event", quantity)))
                .isInstanceOf(InvalidQuantityException.class);

        verify(events, never()).updateSeats(any(), anyInt());
        verify(bookings, never()).insert(any());
    }
}
