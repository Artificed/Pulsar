package tpa.network.bookingservice.infrastructure.adapter.out.grpc;

import io.grpc.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;
import tpa.network.bookingservice.domain.exception.ServiceUnavailableException;
import tpa.network.eventservice.EventCommandServiceGrpc.EventCommandServiceBlockingStub;
import tpa.network.eventservice.EventQueryServiceGrpc.EventQueryServiceBlockingStub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EventServiceGrpcClientTest {

    private final EventQueryServiceBlockingStub queries = mock();
    private final EventCommandServiceBlockingStub commands = mock();
    private final EventServiceGrpcClient client = new EventServiceGrpcClient();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(client, "eventQueryStub", queries);
        ReflectionTestUtils.setField(client, "eventCommandStub", commands);
    }

    @Test
    void returnsNothingForAMissingEvent() {
        when(queries.getEventById(any())).thenThrow(Status.NOT_FOUND.asRuntimeException());

        assertThat(client.getEventById("event")).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = Status.Code.class, names = {"UNAVAILABLE", "INTERNAL", "UNKNOWN"})
    void doesNotMistakeAFailureForAMissingEvent(Status.Code code) {
        when(queries.getEventById(any())).thenThrow(code.toStatus().asRuntimeException());
        when(commands.updateSeats(any())).thenThrow(code.toStatus().asRuntimeException());

        assertThatThrownBy(() -> client.getEventById("event")).isInstanceOf(ServiceUnavailableException.class);
        assertThatThrownBy(() -> client.updateSeats("event", "booking", 1)).isInstanceOf(ServiceUnavailableException.class);
    }
}
