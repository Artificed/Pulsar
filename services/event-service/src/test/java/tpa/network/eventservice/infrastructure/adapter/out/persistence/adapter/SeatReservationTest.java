package tpa.network.eventservice.infrastructure.adapter.out.persistence.adapter;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.mongodb.test.autoconfigure.DataMongoTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mongodb.MongoDBContainer;
import tpa.network.eventservice.infrastructure.adapter.out.persistence.mapper.EventPersistenceMapper;
import tpa.network.eventservice.infrastructure.adapter.out.persistence.mongodb.document.EventDocument;
import tpa.network.eventservice.infrastructure.adapter.out.persistence.mongodb.repository.EventRepository;
import tpa.network.eventservice.infrastructure.config.MongoConfig;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@DataMongoTest
@Import({EventCommandRepositoryAdapter.class, EventPersistenceMapper.class, MongoConfig.class})
class SeatReservationTest {

    @Container
    @ServiceConnection
    private static final MongoDBContainer MONGODB = new MongoDBContainer("mongo:8.3.17");

    private static final String EVENT = "60d5ec49f1a2c72b8c9e0001";
    private static final String BOOKING = "507f1f77bcf86cd799439011";

    @Autowired
    private EventRepository events;

    @Autowired
    private EventCommandRepositoryAdapter adapter;

    @BeforeEach
    void setUp() {
        events.deleteAll();
        events.save(new EventDocument(EVENT, "Title", "", "", LocalDateTime.now(), 60, "", 0, 10, 10));
    }

    @Test
    void takesSeatsOnceWhenTheCallIsRepeated() {
        assertThat(adapter.updateSeats(EVENT, BOOKING, 4)).contains(6);
        assertThat(adapter.updateSeats(EVENT, BOOKING, 4)).contains(6);
        assertThat(seatsAvailable()).isEqualTo(6);
    }

    @Test
    void givesSeatsBackOnceWhenTheCallIsRepeated() {
        adapter.updateSeats(EVENT, BOOKING, 4);

        assertThat(adapter.updateSeats(EVENT, BOOKING, -4)).contains(10);
        assertThat(adapter.updateSeats(EVENT, BOOKING, -4)).contains(10);
        assertThat(seatsAvailable()).isEqualTo(10);
    }

    @Test
    void refusesSeatsForABookingThatWasAlreadyCancelled() {
        assertThat(adapter.updateSeats(EVENT, BOOKING, -4)).contains(10);

        assertThat(adapter.updateSeats(EVENT, BOOKING, 4)).isEmpty();
        assertThat(seatsAvailable()).isEqualTo(10);
    }

    @Test
    void refusesMoreSeatsThanThereAre() {
        assertThat(adapter.updateSeats(EVENT, BOOKING, 11)).isEmpty();
        assertThat(seatsAvailable()).isEqualTo(10);
    }

    @Test
    void refusesSeatsOfAMissingEvent() {
        assertThat(adapter.updateSeats("missing", BOOKING, 1)).isEmpty();
        assertThat(adapter.updateSeats("missing", BOOKING, -1)).isEmpty();
    }

    @Test
    void neverSellsASeatTwice() {
        var booked = IntStream.range(0, 30).parallel()
                .mapToObj(booking -> adapter.updateSeats(EVENT, "booking" + booking, 1))
                .filter(Optional::isPresent)
                .count();

        assertThat(booked).isEqualTo(10);
        assertThat(seatsAvailable()).isZero();
    }

    private int seatsAvailable() {
        return events.findById(EVENT).orElseThrow().getSeatsAvailable();
    }
}
