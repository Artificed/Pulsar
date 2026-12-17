package tpa.network.eventservice.infrastructure.adapter.in.grpc.interceptor;

import io.grpc.Status;
import org.junit.jupiter.api.Test;
import tpa.network.eventservice.domain.exception.EventNotFoundException;
import tpa.network.eventservice.domain.exception.InvalidBookingIdException;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalGrpcExceptionHandlerTest {

    private final GlobalGrpcExceptionHandler handler = new GlobalGrpcExceptionHandler();

    @Test
    void tellsAMissingEventApartFromAFailure() {
        assertThat(handler.handleEventNotFound(new EventNotFoundException()).getCode()).isEqualTo(Status.Code.NOT_FOUND);
        assertThat(handler.handleGenericException(new IllegalStateException("database down")).getCode()).isEqualTo(Status.Code.INTERNAL);
    }

    @Test
    void saysWhatIsWrongWithABadRequest() {
        var status = handler.handleInvalidRequest(new InvalidBookingIdException());

        assertThat(status.getCode()).isEqualTo(Status.Code.INVALID_ARGUMENT);
        assertThat(status.getDescription()).contains("booking ID");
    }

    @Test
    void keepsTheReasonOfAFailurePrivate() {
        assertThat(handler.handleGenericException(new IllegalStateException("database down")).getDescription()).doesNotContain("database");
    }
}
