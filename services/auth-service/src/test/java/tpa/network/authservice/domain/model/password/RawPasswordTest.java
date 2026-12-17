package tpa.network.authservice.domain.model.password;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import tpa.network.authservice.domain.exception.InvalidPasswordException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RawPasswordTest {

    @ParameterizedTest
    @ValueSource(strings = {"Password12345!", "Abcdef1.", "Slash/and.Dot9"})
    void acceptsStrongPasswords(String value) {
        assertThat(new RawPassword(value).value()).isEqualTo(value);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Abc1!", "password12345!", "PASSWORD12345!", "Password!!!!", "Password12345", "Pass word123!",
            "Password12345!éééééééééééééééééééééééééééééé"})
    void rejectsWeakPasswords(String value) {
        assertThatThrownBy(() -> new RawPassword(value)).isInstanceOf(InvalidPasswordException.class);
    }
}
