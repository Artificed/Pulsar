package tpa.network.bookingservice.domain.port.out.grpc;

import tpa.network.bookingservice.domain.readmodel.EventReadModel;

import java.util.Optional;

public interface EventServicePort {
    Optional<EventReadModel> getEventById(String eventId);
    
    record UpdateSeatsResult(boolean success, int seatsAvailable, String errorMessage) {}
    UpdateSeatsResult updateSeats(String eventId, String bookingId, int quantity);
}
