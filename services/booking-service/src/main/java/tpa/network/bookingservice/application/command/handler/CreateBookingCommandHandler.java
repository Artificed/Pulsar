package tpa.network.bookingservice.application.command.handler;

import java.time.Instant;

import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tpa.network.bookingservice.domain.exception.EventAlreadyPassedException;
import tpa.network.bookingservice.domain.exception.EventNotFoundException;
import tpa.network.bookingservice.domain.exception.InsufficientSeatsException;
import tpa.network.bookingservice.domain.exception.ServiceUnavailableException;
import tpa.network.bookingservice.domain.exception.UserNotFoundException;
import tpa.network.bookingservice.domain.model.booking.Booking;
import tpa.network.bookingservice.domain.model.shared.Id;
import tpa.network.bookingservice.domain.port.in.command.CreateBookingCommand;
import tpa.network.bookingservice.domain.port.out.command.BookingCommandRepositoryPort;
import tpa.network.bookingservice.domain.port.out.grpc.EventServicePort;
import tpa.network.bookingservice.domain.port.out.grpc.UserServicePort;

@Slf4j
@Service
@RequiredArgsConstructor
public class CreateBookingCommandHandler implements CreateBookingCommand {
    private final BookingCommandRepositoryPort commandRepository;
    private final UserServicePort userServicePort;
    private final EventServicePort eventServicePort;

    @Override
    public Id execute(CreateBookingRequest request) {
        log.info("Executing CreateBookingCommand for userId: {}, eventId: {}, quantity: {}", 
                request.userId(), request.eventId(), request.quantity());

        Booking booking = Booking.create(
                request.userId(),
                request.eventId(),
                request.quantity()
        );
        
        if (!userServicePort.existsById(request.userId())) {
            log.warn("Failed to create booking - user not found with id: {}", request.userId());
            throw new UserNotFoundException(request.userId());
        }

        var eventOpt = eventServicePort.getEventById(request.eventId());
        if (eventOpt.isEmpty()) {
            log.warn("Failed to create booking - event not found with id: {}", request.eventId());
            throw new EventNotFoundException(request.eventId());
        }
        
        var event = eventOpt.get();
        if (event.datetime().isBefore(Instant.now())) {
            log.warn("Failed to create booking - event {} has already passed", request.eventId());
            throw new EventAlreadyPassedException(request.eventId());
        }

        try {
            reserveSeats(booking);
            commandRepository.insert(booking);
        } catch (InsufficientSeatsException e) {
            throw e;
        } catch (RuntimeException e) {
            releaseSeats(booking);
            throw e;
        }

        log.info("Successfully created booking with id: {}", booking.getId().getValue());
        return booking.getId();
    }

    private void reserveSeats(Booking booking) {
        var eventId = booking.getEventId().getValue();
        var quantity = booking.getQuantity().getValue();

        var result = eventServicePort.updateSeats(eventId, booking.getId().getValue(), quantity);
        if (!result.success()) {
            log.warn("Failed to reserve seats for event {}. Reason: {}", eventId, result.errorMessage());
            throw new InsufficientSeatsException(eventId, quantity);
        }
        log.info("Successfully reserved {} seats for event {}. Remaining seats: {}", quantity, eventId, result.seatsAvailable());
    }

    private void releaseSeats(Booking booking) {
        var eventId = booking.getEventId().getValue();
        var quantity = booking.getQuantity().getValue();

        try {
            eventServicePort.updateSeats(eventId, booking.getId().getValue(), -quantity);
            log.warn("Released {} seats of event {}, the booking couldn't be saved", quantity, eventId);
        } catch (ServiceUnavailableException e) {
            log.error("Couldn't release {} seats of event {} held for booking {}", quantity, eventId, booking.getId().getValue());
        }
    }
}
