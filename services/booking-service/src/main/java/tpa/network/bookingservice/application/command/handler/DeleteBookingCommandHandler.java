package tpa.network.bookingservice.application.command.handler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tpa.network.bookingservice.domain.exception.BookingNotFoundException;
import tpa.network.bookingservice.domain.exception.ServiceUnavailableException;
import tpa.network.bookingservice.domain.model.shared.Id;
import tpa.network.bookingservice.domain.port.in.command.DeleteBookingCommand;
import tpa.network.bookingservice.domain.port.out.command.BookingCommandRepositoryPort;
import tpa.network.bookingservice.domain.port.out.grpc.EventServicePort;

@Slf4j
@Service
@RequiredArgsConstructor
public class DeleteBookingCommandHandler implements DeleteBookingCommand {
    private final BookingCommandRepositoryPort commandRepository;
    private final EventServicePort eventServicePort;

    @Override
    public Id execute(DeleteBookingRequest request) {
        log.info("Executing DeleteBookingCommand for bookingId: {}", request.id());
        
        var booking = commandRepository.deleteByIdAndUserId(request.id(), request.userId())
                .orElseThrow(() -> {
                    log.warn("Failed to delete booking - booking not found with id: {}", request.id());
                    return new BookingNotFoundException();
                });

        var eventId = booking.getEventId().getValue();
        var quantity = booking.getQuantity().getValue();
        try {
            var updateResult = eventServicePort.updateSeats(eventId, booking.getId().getValue(), -quantity);
            if (!updateResult.success()) {
                log.error("Failed to release {} seats for event {}. Reason: {}",
                        quantity, eventId, updateResult.errorMessage());
            }
        } catch (ServiceUnavailableException e) {
            log.warn("Restoring booking {}, its seats can't be released: {}", booking.getId().getValue(), e.getMessage());
            commandRepository.insert(booking);
            throw e;
        }

        log.info("Successfully deleted booking with id: {}", booking.getId().getValue());
        return booking.getId();
    }
}
