package tpa.network.bookingservice.infrastructure.adapter.in.rest.exception;

import io.grpc.Status;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tpa.network.bookingservice.domain.exception.ServiceUnavailableException;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    @Test
    void answers503WhenAnotherServiceIsDown() {
        var exception = new ServiceUnavailableException("event-service", Status.UNAVAILABLE.asRuntimeException());

        var response = new GlobalExceptionHandler().handleServiceUnavailableException(exception);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }
}
