package tpa.network.eventservice.infrastructure.adapter.in.grpc.interceptor;

import io.grpc.Status;
import lombok.extern.slf4j.Slf4j;
import net.devh.boot.grpc.server.advice.GrpcAdvice;
import net.devh.boot.grpc.server.advice.GrpcExceptionHandler;
import tpa.network.eventservice.domain.exception.EventNotFoundException;
import tpa.network.eventservice.domain.exception.InvalidBookingIdException;
import tpa.network.eventservice.domain.exception.InvalidCapacityException;
import tpa.network.eventservice.domain.exception.InvalidDateTimeException;
import tpa.network.eventservice.domain.exception.InvalidPriceException;
import tpa.network.eventservice.domain.exception.InvalidTitleException;

@Slf4j
@GrpcAdvice
public class GlobalGrpcExceptionHandler {

    @GrpcExceptionHandler(EventNotFoundException.class)
    public Status handleEventNotFound(EventNotFoundException ex) {
        return Status.NOT_FOUND.withDescription(ex.getMessage()).withCause(ex);
    }

    @GrpcExceptionHandler({
            InvalidBookingIdException.class,
            InvalidTitleException.class,
            InvalidPriceException.class,
            InvalidCapacityException.class,
            InvalidDateTimeException.class
    })
    public Status handleInvalidRequest(Exception ex) {
        return Status.INVALID_ARGUMENT.withDescription(ex.getMessage()).withCause(ex);
    }

    @GrpcExceptionHandler(Exception.class)
    public Status handleGenericException(Exception ex) {
        log.error("Unexpected exception: {}", ex.getMessage(), ex);
        return Status.INTERNAL.withDescription("Internal server error").withCause(ex);
    }
}
