package tpa.network.eventservice.application.command.handler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tpa.network.eventservice.domain.exception.InvalidBookingIdException;
import tpa.network.eventservice.domain.port.in.command.UpdateSeatsCommand.UpdateSeatsRequest;
import tpa.network.eventservice.domain.port.out.command.EventCommandRepositoryPort;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class UpdateSeatsCommandHandlerTest {

    private static final String BOOKING = "507f1f77bcf86cd799439011";

    private final EventCommandRepositoryPort events = mock();
    private final UpdateSeatsCommandHandler handler = new UpdateSeatsCommandHandler(events);

    @Test
    void saysHowManySeatsAreLeft() {
        when(events.updateSeats("event", BOOKING, 2)).thenReturn(Optional.of(8));

        var response = handler.execute(new UpdateSeatsRequest("event", BOOKING, 2));

        assertThat(response.success()).isTrue();
        assertThat(response.seatsAvailable()).isEqualTo(8);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "booking.1", "$booking"})
    void refusesSeatsWithoutAValidBookingId(String bookingId) {
        assertThatThrownBy(() -> handler.execute(new UpdateSeatsRequest("event", bookingId, 2)))
                .isInstanceOf(InvalidBookingIdException.class);

        verifyNoInteractions(events);
    }
}
