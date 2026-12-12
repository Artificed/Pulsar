package tpa.network.bookingservice.domain.port.out.query;

import tpa.network.bookingservice.domain.readmodel.BookingReadModel;

import java.util.List;
import java.util.Optional;

public interface BookingQueryRepositoryPort {
    Optional<BookingReadModel> findByIdAndUserId(String id, String userId);
    List<BookingReadModel> findByUserId(String userId);
}
