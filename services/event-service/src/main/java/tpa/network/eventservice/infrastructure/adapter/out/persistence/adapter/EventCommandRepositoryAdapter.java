package tpa.network.eventservice.infrastructure.adapter.out.persistence.adapter;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.AggregationUpdate;
import org.springframework.data.mongodb.core.aggregation.ArithmeticOperators;
import org.springframework.data.mongodb.core.aggregation.ConditionalOperators;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.mongodb.core.query.UpdateDefinition;
import org.springframework.stereotype.Repository;
import tpa.network.eventservice.domain.model.event.Event;
import tpa.network.eventservice.domain.model.shared.Id;
import tpa.network.eventservice.domain.port.out.command.EventCommandRepositoryPort;
import tpa.network.eventservice.infrastructure.adapter.out.persistence.mapper.EventPersistenceMapper;
import tpa.network.eventservice.infrastructure.adapter.out.persistence.mongodb.document.EventDocument;
import tpa.network.eventservice.infrastructure.adapter.out.persistence.mongodb.repository.EventRepository;

import java.util.Optional;

@Slf4j
@Repository
@RequiredArgsConstructor
public class EventCommandRepositoryAdapter implements EventCommandRepositoryPort {
    private final EventRepository repository;
    private final EventPersistenceMapper mapper;
    private final MongoTemplate mongoTemplate;

    @Override
    public Event insert(Event event) {
        log.debug("Inserting event into database with id: {}", event.getId().getValue());
        
        var eventDocument = mapper.toDocument(event);
        var insertedEvent = repository.save(eventDocument);
        
        log.debug("Successfully inserted event with id: {}", insertedEvent.getId());
        return mapper.toEvent(insertedEvent);
    }

    @Override
    public Id deleteById(String id) {
        log.debug("Deleting event from database with id: {}", id);
        
        repository.deleteById(id);
        
        log.debug("Successfully deleted event with id: {}", id);
        return Id.fromString(id);
    }

    @Override
    public Optional<Integer> updateSeats(String eventId, String bookingId, int quantity) {
        log.debug("Taking {} seats of event {} for booking {}", quantity, eventId, bookingId);

        var reservation = "reservations." + bookingId;
        return quantity > 0 ? takeSeats(eventId, reservation, quantity) : giveSeatsBack(eventId, reservation);
    }

    private Optional<Integer> takeSeats(String eventId, String reservation, int quantity) {
        var free = new Query(Criteria.where("_id").is(eventId)
                .and("seatsAvailable").gte(quantity)
                .and(reservation).exists(false));
        var taken = new Query(Criteria.where("_id").is(eventId).and(reservation).gt(0));

        return change(free, new Update().inc("seatsAvailable", -quantity).set(reservation, quantity))
                .or(() -> Optional.ofNullable(mongoTemplate.findOne(taken, EventDocument.class))
                        .map(EventDocument::getSeatsAvailable));
    }

    private Optional<Integer> giveSeatsBack(String eventId, String reservation) {
        var held = ConditionalOperators.ifNull(reservation).then(0);

        return change(new Query(Criteria.where("_id").is(eventId)), AggregationUpdate.update()
                .set("seatsAvailable").toValue(ArithmeticOperators.valueOf("seatsAvailable").add(held))
                .set(reservation).toValue(0));
    }

    private Optional<Integer> change(Query event, UpdateDefinition update) {
        var options = FindAndModifyOptions.options().returnNew(true);
        return Optional.ofNullable(mongoTemplate.findAndModify(event, update, options, EventDocument.class))
                .map(EventDocument::getSeatsAvailable);
    }
}
