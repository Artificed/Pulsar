package tpa.network.bookingservice.infrastructure.adapter.out.persistence.adapter;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;
import tpa.network.bookingservice.domain.model.booking.Booking;
import tpa.network.bookingservice.domain.port.out.command.BookingCommandRepositoryPort;
import tpa.network.bookingservice.infrastructure.adapter.out.persistence.mapper.BookingPersistenceMapper;
import tpa.network.bookingservice.infrastructure.adapter.out.persistence.mongodb.repository.BookingRepository;

import java.util.Optional;

@Slf4j
@Repository
@RequiredArgsConstructor
public class BookingCommandRepositoryAdapter implements BookingCommandRepositoryPort {
    private final BookingRepository repository;
    private final BookingPersistenceMapper mapper;

    @Override
    public Booking insert(Booking booking) {
        log.debug("Inserting booking into database");
        var bookingDocument = mapper.toDocument(booking);
        var insertedBooking = repository.save(bookingDocument);
        log.debug("Successfully inserted booking with id: {}", insertedBooking.getId());
        return mapper.toBooking(insertedBooking);
    }

    @Override
    public Optional<Booking> findByIdAndUserId(String id, String userId) {
        log.debug("Finding booking in database with id: {}", id);
        return repository.findByIdAndUserId(id, userId)
                .map(mapper::toBooking);
    }

    @Override
    public void deleteByIdAndUserId(String id, String userId) {
        log.debug("Deleting booking from database with id: {}", id);
        repository.deleteByIdAndUserId(id, userId);
    }
}
