package tpa.network.eventservice.infrastructure.adapter.in.grpc.mapper;

import org.junit.jupiter.api.Test;
import tpa.network.eventservice.application.mapper.EventMapper;
import tpa.network.eventservice.domain.model.event.Event;

import static org.assertj.core.api.Assertions.assertThat;

class EventGrpcMapperTest {

    @Test
    void sendsAnEventWithoutAPicture() {
        var event = Event.create("Title", null, null, "2099-01-31T19:00", 60, null, 0, 100);

        assertThat(new EventGrpcMapper().toProto(new EventMapper().toReadModel(event)).getImageUrl()).isEmpty();
    }
}
