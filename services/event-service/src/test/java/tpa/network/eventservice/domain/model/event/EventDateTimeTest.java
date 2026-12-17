package tpa.network.eventservice.domain.model.event;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import tpa.network.eventservice.domain.exception.InvalidDateTimeException;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EventDateTimeTest {

    @Test
    void readsTimesAsTheTimeAtTheVenue() {
        var datetime = EventDateTime.reconstruct(LocalDateTime.parse("2026-12-19T19:00"));

        assertThat(datetime.toOffsetDateTime()).isEqualTo(OffsetDateTime.parse("2026-12-19T19:00+07:00"));
    }

    @Test
    void comparesWithTheClockAtTheVenue() {
        var now = LocalDateTime.now(EventDateTime.VENUE_ZONE);

        assertThat(EventDateTime.fromString(now.plusMinutes(5).toString())).isNotNull();
        assertThatThrownBy(() -> EventDateTime.fromString(now.minusMinutes(5).toString())).isInstanceOf(InvalidDateTimeException.class);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"tomorrow", "2027-01-31", "19:00"})
    void rejectsAnythingThatIsNotATime(String value) {
        assertThatThrownBy(() -> EventDateTime.fromString(value)).isInstanceOf(InvalidDateTimeException.class);
    }
}
