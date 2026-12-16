package tpa.network.authservice.application.handler;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tpa.network.authservice.domain.exception.InvalidTokenException;
import tpa.network.authservice.domain.exception.ServiceUnavailableException;
import tpa.network.authservice.domain.model.shared.Id;
import tpa.network.authservice.domain.port.in.RefreshTokenUseCase.RefreshTokenRequest;
import tpa.network.authservice.domain.port.out.TokenServicePort;
import tpa.network.authservice.domain.port.out.UserServicePort;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RefreshTokenHandlerTest {

    private static final String USER_ID = "507f1f77bcf86cd799439011";

    private final TokenServicePort tokens = mock();
    private final UserServicePort users = mock();
    private final RefreshTokenHandler handler = new RefreshTokenHandler(tokens, users);

    @BeforeEach
    void setUp() {
        when(tokens.validateRefreshToken("token")).thenReturn(Id.fromString(USER_ID));
    }

    @Test
    void refusesATokenWhoseUserIsGone() {
        when(users.getUserById(USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> handler.execute(new RefreshTokenRequest("token"))).isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void doesNotBlameTheTokenWhenUserServiceIsDown() {
        when(users.getUserById(USER_ID)).thenThrow(new ServiceUnavailableException("user-service", null));

        assertThatThrownBy(() -> handler.execute(new RefreshTokenRequest("token"))).isInstanceOf(ServiceUnavailableException.class);
    }
}
