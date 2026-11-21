package tpa.network.bookingservice.domain.port.out.command;

import tpa.network.bookingservice.domain.model.booking.Booking;

import java.util.Optional;

public interface BookingCommandRepositoryPort {
    Booking insert(Booking booking);
    Optional<Booking> deleteByIdAndUserId(String id, String userId);
}
