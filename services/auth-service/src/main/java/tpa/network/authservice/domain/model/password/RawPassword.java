package tpa.network.authservice.domain.model.password;

import tpa.network.authservice.domain.exception.InvalidPasswordException;

import java.util.regex.Pattern;

public record RawPassword(String value) {

    private static final Pattern RULE =
            Pattern.compile("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z\\d\\s])\\S{8,72}$");

    public RawPassword {
        if (value == null || !RULE.matcher(value).matches()) {
            throw new InvalidPasswordException(
                    "Password must be 8 to 72 characters long and contain uppercase and lowercase letters, "
                            + "a number, and a special character");
        }
    }
}
