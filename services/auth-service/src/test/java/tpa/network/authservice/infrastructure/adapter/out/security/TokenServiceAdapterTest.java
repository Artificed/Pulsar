package tpa.network.authservice.infrastructure.adapter.out.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import tpa.network.authservice.domain.exception.InvalidTokenException;
import tpa.network.authservice.domain.model.shared.Id;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(
        classes = TokenServiceAdapter.class,
        webEnvironment = WebEnvironment.NONE,
        properties = "jwt.secret=test-only-secret-that-is-64-characters-long-like-the-real-one-is"
)
class TokenServiceAdapterTest {

    private static final Id USER_ID = Id.fromString("alice");

    @Autowired
    private TokenServiceAdapter tokenService;

    @Test
    void signsWithHs256EvenWhenTheSecretIsLong() {
        assertThat(header(tokenService.generateAccessToken(USER_ID, "alice", "alice@example.com"))).contains("\"HS256\"");
        assertThat(header(tokenService.generateRefreshToken(USER_ID))).contains("\"HS256\"");
    }

    @Test
    void doesNotAcceptRefreshTokensAsAccessTokens() {
        var refreshToken = tokenService.generateRefreshToken(USER_ID);

        assertThat(tokenService.validateRefreshToken(refreshToken)).isEqualTo(USER_ID);
        assertThatThrownBy(() -> tokenService.validateAccessToken(refreshToken)).isInstanceOf(InvalidTokenException.class);
    }

    private static String header(String token) {
        return new String(Base64.getUrlDecoder().decode(token.split("\\.")[0]), StandardCharsets.UTF_8);
    }
}
