package tpa.network.authservice.domain.model.password;

import tpa.network.authservice.domain.exception.InvalidPasswordException;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

public record RawPassword(String value) {

    private static final Pattern RULE =
            Pattern.compile("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z\\d\\s])\\S{8,72}$");

    private static final int MAX_BYTES = 72;

    public RawPassword {
        if (value == null || !RULE.matcher(value).matches() || value.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new InvalidPasswordException(
                    "Password must be 8 to 72 characters long without spaces and contain uppercase and lowercase letters, "
                            + "a number, and a special character");
        }
    }
}
