package tpa.network.authservice.infrastructure.adapter.in.rest.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tpa.network.authservice.domain.exception.InvalidCredentialsException;
import tpa.network.authservice.domain.exception.InvalidPasswordException;
import tpa.network.authservice.domain.exception.InvalidTokenException;
import tpa.network.authservice.domain.exception.InvalidUserDetailsException;
import tpa.network.authservice.domain.exception.ServiceUnavailableException;
import tpa.network.authservice.domain.exception.UserAlreadyExistsException;

import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler({InvalidPasswordException.class, InvalidUserDetailsException.class})
    public ResponseEntity<ErrorResponse> handleInvalidDetails(RuntimeException ex) {
        return refuse(HttpStatus.BAD_REQUEST, ex);
    }

    @ExceptionHandler({InvalidCredentialsException.class, InvalidTokenException.class})
    public ResponseEntity<ErrorResponse> handleUnauthorized(RuntimeException ex) {
        return refuse(HttpStatus.UNAUTHORIZED, ex);
    }

    @ExceptionHandler(UserAlreadyExistsException.class)
    public ResponseEntity<ErrorResponse> handleUserAlreadyExists(UserAlreadyExistsException ex) {
        return refuse(HttpStatus.CONFLICT, ex);
    }

    @ExceptionHandler(ServiceUnavailableException.class)
    public ResponseEntity<ErrorResponse> handleServiceUnavailable(ServiceUnavailableException ex) {
        log.error("Service unavailable exception: {} ({})", ex.getMessage(), ex.getCause().getMessage());
        return respond(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGenericException(Exception ex) {
        log.error("Unexpected exception: {}", ex.getMessage(), ex);
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred");
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request
    ) {
        var message = ex instanceof MethodArgumentNotValidException invalid
                ? invalid.getAllErrors().stream().map(ObjectError::getDefaultMessage).sorted().collect(Collectors.joining(", "))
                : HttpStatus.valueOf(status.value()).getReasonPhrase();
        log.warn("Request refused with {}: {}", status.value(), message);
        return new ResponseEntity<>(new ErrorResponse(status.value(), message), headers, status);
    }

    private ResponseEntity<ErrorResponse> refuse(HttpStatus status, RuntimeException ex) {
        log.warn("Request refused with {}: {}", status.value(), ex.getMessage());
        return respond(status, ex.getMessage());
    }

    private static ResponseEntity<ErrorResponse> respond(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(new ErrorResponse(status.value(), message));
    }
}
