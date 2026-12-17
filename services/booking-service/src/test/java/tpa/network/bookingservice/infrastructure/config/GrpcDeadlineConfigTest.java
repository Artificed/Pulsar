package tpa.network.bookingservice.infrastructure.config;

import io.grpc.Server;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tpa.network.eventservice.EventQueryServiceGrpc;
import tpa.network.eventservice.GetEventByIdRequest;
import tpa.network.eventservice.GetEventByIdResponse;

import java.io.IOException;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GrpcDeadlineConfigTest {

    private Server server;

    @BeforeEach
    void setUp() throws IOException {
        server = InProcessServerBuilder.forName("silent").addService(new SilentEventService()).build().start();
    }

    @AfterEach
    void tearDown() {
        server.shutdownNow();
    }

    @Test
    void stopsWaitingForAServiceThatNeverAnswers() {
        var channel = InProcessChannelBuilder.forName("silent")
                .intercept(new GrpcDeadlineConfig().grpcDeadlineInterceptor(Duration.ofMillis(100)))
                .build();
        var events = EventQueryServiceGrpc.newBlockingStub(channel);

        assertThatThrownBy(() -> events.getEventById(GetEventByIdRequest.newBuilder().setId("event").build()))
                .isInstanceOfSatisfying(StatusRuntimeException.class, e ->
                        assertThat(e.getStatus().getCode()).isEqualTo(Status.Code.DEADLINE_EXCEEDED));

        channel.shutdownNow();
    }

    private static class SilentEventService extends EventQueryServiceGrpc.EventQueryServiceImplBase {
        @Override
        public void getEventById(GetEventByIdRequest request, StreamObserver<GetEventByIdResponse> responses) {
        }
    }
}
