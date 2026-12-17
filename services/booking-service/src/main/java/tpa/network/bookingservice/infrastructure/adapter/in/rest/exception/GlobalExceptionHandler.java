package tpa.network.bookingservice.infrastructure.adapter.in.rest.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tpa.network.bookingservice.domain.exception.BookingNotFoundException;
import tpa.network.bookingservice.domain.exception.EventAlreadyPassedException;
import tpa.network.bookingservice.domain.exception.EventNotFoundException;
import tpa.network.bookingservice.domain.exception.InsufficientSeatsException;
import tpa.network.bookingservice.domain.exception.InvalidEventIdFormatException;
import tpa.network.bookingservice.domain.exception.InvalidQuantityException;
import tpa.network.bookingservice.domain.exception.InvalidUserIdFormatException;
import tpa.network.bookingservice.domain.exception.ServiceUnavailableException;
import tpa.network.bookingservice.domain.exception.UserNotFoundException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler({
            BookingNotFoundException.class,
            EventNotFoundException.class,
            UserNotFoundException.class
    })
    public ResponseEntity<ErrorResponse> handleNotFound(RuntimeException e) {
        return refuse(HttpStatus.NOT_FOUND, e);
    }

    @ExceptionHandler({
            EventAlreadyPassedException.class,
            InvalidEventIdFormatException.class,
            InvalidQuantityException.class,
            InvalidUserIdFormatException.class
    })
    public ResponseEntity<ErrorResponse> handleInvalidBooking(RuntimeException e) {
        return refuse(HttpStatus.BAD_REQUEST, e);
    }

    @ExceptionHandler(InsufficientSeatsException.class)
    public ResponseEntity<ErrorResponse> handleInsufficientSeats(InsufficientSeatsException e) {
        return refuse(HttpStatus.CONFLICT, e);
    }

    @ExceptionHandler(ServiceUnavailableException.class)
    public ResponseEntity<ErrorResponse> handleServiceUnavailable(ServiceUnavailableException e) {
        log.error("Service unavailable exception: {} ({})", e.getMessage(), e.getCause().getMessage());
        return respond(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGenericException(Exception e) {
        log.error("Internal server error: {}", e.getMessage(), e);
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, "An internal error occurred");
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception e, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request
    ) {
        var message = HttpStatus.valueOf(status.value()).getReasonPhrase();
        log.warn("Request refused with {}: {}", status.value(), message);
        return new ResponseEntity<>(ErrorResponse.of(message, status.value()), headers, status);
    }

    private ResponseEntity<ErrorResponse> refuse(HttpStatus status, RuntimeException e) {
        log.warn("Request refused with {}: {}", status.value(), e.getMessage());
        return respond(status, e.getMessage());
    }

    private static ResponseEntity<ErrorResponse> respond(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(ErrorResponse.of(message, status.value()));
    }
}
