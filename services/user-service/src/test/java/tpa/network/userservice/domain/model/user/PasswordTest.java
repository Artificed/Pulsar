package tpa.network.userservice.domain.model.user;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import tpa.network.userservice.domain.exception.InvalidPasswordFormatException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PasswordTest {

    private static final String HASH = "$2a$10$py6GcMfLnOXGoMV3CBpRiuBGo9AsbKD0aaPn684fmXjrkWqKyh50y";

    @Test
    void acceptsHashesContainingDotsAndSlashes() {
        var hash = HASH.substring(0, 58) + "./";
        assertThat(Password.fromString(HASH).getValue()).isEqualTo(HASH);
        assertThat(Password.fromString(hash).getValue()).isEqualTo(hash);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Password12345!", "$2a$10$short"})
    void rejectsAnythingThatIsNotAHash(String value) {
        assertThatThrownBy(() -> Password.fromString(value)).isInstanceOf(InvalidPasswordFormatException.class);
    }
}
