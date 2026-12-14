package tpa.network.userservice.domain.model.user;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import tpa.network.userservice.domain.exception.InvalidEmailFormatException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmailTest {

    @Test
    void treatsCapitalsAsTheSameAddress() {
        assertThat(Email.fromString("Maya@Example.com")).isEqualTo(Email.fromString("maya@example.com"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"maya", "maya@example", "@example.com", "maya @example.com"})
    void rejectsAnythingThatIsNotAnAddress(String value) {
        assertThatThrownBy(() -> Email.fromString(value)).isInstanceOf(InvalidEmailFormatException.class);
    }
}
