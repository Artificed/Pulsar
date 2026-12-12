package tpa.network.userservice.domain.model.user;

import lombok.Value;
import tpa.network.userservice.domain.exception.InvalidPasswordFormatException;

import java.util.regex.Pattern;

@Value
public class Password {

    private static final Pattern BCRYPT_HASH = Pattern.compile("^\\$2[aby]\\$\\d{2}\\$[./A-Za-z\\d]{53}$");

    String value;

    public static Password fromString(String value) {
        if (value == null || !BCRYPT_HASH.matcher(value).matches()) {
            throw new InvalidPasswordFormatException("Password must be stored as a bcrypt hash");
        }
        return new Password(value);
    }
}
