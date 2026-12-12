package tpa.network.authservice.infrastructure.adapter.out.grpc;

import io.grpc.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;
import tpa.network.authservice.domain.exception.InvalidUserDetailsException;
import tpa.network.authservice.domain.exception.ServiceUnavailableException;
import tpa.network.authservice.domain.exception.UserAlreadyExistsException;
import tpa.network.userservice.UserCommandServiceGrpc.UserCommandServiceBlockingStub;
import tpa.network.userservice.UserQueryServiceGrpc.UserQueryServiceBlockingStub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UserServiceGrpcAdapterTest {

    private final UserQueryServiceBlockingStub queries = mock();
    private final UserCommandServiceBlockingStub commands = mock();
    private final UserServiceGrpcAdapter adapter = new UserServiceGrpcAdapter();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(adapter, "userQueryStub", queries);
        ReflectionTestUtils.setField(adapter, "userCommandStub", commands);
    }

    @ParameterizedTest
    @EnumSource(value = Status.Code.class, names = {"NOT_FOUND", "INVALID_ARGUMENT"})
    void returnsNothingForAnUnknownUser(Status.Code code) {
        when(queries.getUserByEmail(any())).thenThrow(code.toStatus().asRuntimeException());
        when(queries.getUserById(any())).thenThrow(code.toStatus().asRuntimeException());

        assertThat(adapter.getUserByEmail("alice@example.com")).isEmpty();
        assertThat(adapter.getUserById("1")).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = Status.Code.class, names = {"UNAVAILABLE", "INTERNAL", "UNKNOWN"})
    void doesNotMistakeAFailureForAnUnknownUser(Status.Code code) {
        when(queries.getUserByEmail(any())).thenThrow(code.toStatus().asRuntimeException());
        when(queries.getUserById(any())).thenThrow(code.toStatus().asRuntimeException());
        when(commands.createUser(any())).thenThrow(code.toStatus().asRuntimeException());

        assertThatThrownBy(() -> adapter.getUserByEmail("alice@example.com")).isInstanceOf(ServiceUnavailableException.class);
        assertThatThrownBy(() -> adapter.getUserById("1")).isInstanceOf(ServiceUnavailableException.class);
        assertThatThrownBy(() -> adapter.createUser("alice", "alice@example.com", "hash")).isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    void tellsWhyAUserCannotBeCreated() {
        when(commands.createUser(any()))
                .thenThrow(Status.INVALID_ARGUMENT.withDescription("Invalid email").asRuntimeException())
                .thenThrow(Status.ALREADY_EXISTS.withDescription("Email taken").asRuntimeException());

        assertThatThrownBy(() -> adapter.createUser("alice", "nope", "hash"))
                .isInstanceOf(InvalidUserDetailsException.class)
                .hasMessage("Invalid email");
        assertThatThrownBy(() -> adapter.createUser("alice", "alice@example.com", "hash"))
                .isInstanceOf(UserAlreadyExistsException.class)
                .hasMessage("Email taken");
    }
}
