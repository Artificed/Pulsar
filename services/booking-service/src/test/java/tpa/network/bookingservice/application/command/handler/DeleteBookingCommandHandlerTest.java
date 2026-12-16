package tpa.network.bookingservice.application.command.handler;

import org.junit.jupiter.api.Test;
import tpa.network.bookingservice.domain.exception.BookingNotFoundException;
import tpa.network.bookingservice.domain.exception.ServiceUnavailableException;
import tpa.network.bookingservice.domain.model.booking.Booking;
import tpa.network.bookingservice.domain.port.in.command.DeleteBookingCommand.DeleteBookingRequest;
import tpa.network.bookingservice.domain.port.out.command.BookingCommandRepositoryPort;
import tpa.network.bookingservice.domain.port.out.grpc.EventServicePort;
import tpa.network.bookingservice.domain.port.out.grpc.EventServicePort.UpdateSeatsResult;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DeleteBookingCommandHandlerTest {

    private final BookingCommandRepositoryPort bookings = mock();
    private final EventServicePort events = mock();
    private final DeleteBookingCommandHandler handler = new DeleteBookingCommandHandler(bookings, events);

    @Test
    void givesTheSeatsBack() {
        var booking = Booking.create("alice", "event", 3);
        when(bookings.findByIdAndUserId("1", "alice")).thenReturn(Optional.of(booking));
        when(events.updateSeats("event", booking.getId().getValue(), -3)).thenReturn(new UpdateSeatsResult(true, 53, ""));

        assertThat(handler.execute(new DeleteBookingRequest("1", "alice"))).isEqualTo(booking.getId());

        var inOrder = inOrder(events, bookings);
        inOrder.verify(events).updateSeats("event", booking.getId().getValue(), -3);
        inOrder.verify(bookings).deleteByIdAndUserId("1", "alice");
    }

    @Test
    void keepsTheBookingWhenItsSeatsCannotBeReleased() {
        var booking = Booking.create("alice", "event", 3);
        when(bookings.findByIdAndUserId("1", "alice")).thenReturn(Optional.of(booking));
        when(events.updateSeats("event", booking.getId().getValue(), -3)).thenThrow(new ServiceUnavailableException("event-service", null));

        assertThatThrownBy(() -> handler.execute(new DeleteBookingRequest("1", "alice")))
                .isInstanceOf(ServiceUnavailableException.class);

        verify(bookings, never()).deleteByIdAndUserId(any(), any());
    }

    @Test
    void doesNotTouchSeatsWhenNothingWasCancelled() {
        when(bookings.findByIdAndUserId("1", "alice")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> handler.execute(new DeleteBookingRequest("1", "alice")))
                .isInstanceOf(BookingNotFoundException.class);

        verifyNoInteractions(events);
    }
}
