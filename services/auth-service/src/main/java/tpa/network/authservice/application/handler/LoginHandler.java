package tpa.network.authservice.application.handler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tpa.network.authservice.domain.exception.InvalidCredentialsException;
import tpa.network.authservice.domain.model.shared.Id;
import tpa.network.authservice.domain.port.in.LoginUseCase;
import tpa.network.authservice.domain.port.out.PasswordEncoderPort;
import tpa.network.authservice.domain.port.out.TokenServicePort;
import tpa.network.authservice.domain.port.out.UserServicePort;

@Slf4j
@Service
@RequiredArgsConstructor
public class LoginHandler implements LoginUseCase {
    private static final String UNKNOWN_USER_HASH = "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final UserServicePort userServicePort;
    private final PasswordEncoderPort passwordEncoderPort;
    private final TokenServicePort tokenServicePort;

    @Override
    public LoginResponse execute(LoginRequest request) {
        log.info("Attempting login for email: {}", request.email());

        var userOpt = userServicePort.getUserByEmail(request.email());
        var passwordHash = userOpt.map(UserServicePort.UserDto::passwordHash).orElse(UNKNOWN_USER_HASH);
        var passwordMatches = passwordEncoderPort.matches(request.password(), passwordHash);
        if (userOpt.isEmpty() || !passwordMatches) {
            throw new InvalidCredentialsException();
        }

        var user = userOpt.get();
        var userId = Id.fromString(user.id());
        var accessToken = tokenServicePort.generateAccessToken(userId, user.username(), user.email());
        var refreshToken = tokenServicePort.generateRefreshToken(userId);
        var expiresIn = tokenServicePort.getAccessTokenExpirationTime();

        log.info("Login successful for user: {}", user.id());

        return new LoginResponse(accessToken, refreshToken, expiresIn, userId.getValue());
    }
}
