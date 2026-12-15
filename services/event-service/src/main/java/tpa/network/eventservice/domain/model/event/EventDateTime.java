package tpa.network.eventservice.domain.model.event;

import lombok.Value;
import tpa.network.eventservice.domain.exception.InvalidDateTimeException;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;

@Value
public class EventDateTime {

    public static final ZoneId VENUE_ZONE = ZoneId.of("Asia/Jakarta");

    LocalDateTime value;

    public static EventDateTime fromString(String value) {
        var datetime = reconstruct(parse(value));
        if (datetime.value.isBefore(LocalDateTime.now(VENUE_ZONE))) {
            throw new InvalidDateTimeException("Event date and time cannot be in the past!");
        }
        return datetime;
    }

    public static EventDateTime reconstruct(LocalDateTime value) {
        if (value == null) {
            throw new InvalidDateTimeException("Event date and time cannot be null!");
        }
        return new EventDateTime(value);
    }

    public OffsetDateTime toOffsetDateTime() {
        return value.atZone(VENUE_ZONE).toOffsetDateTime();
    }

    private static LocalDateTime parse(String value) {
        try {
            return value == null ? null : LocalDateTime.parse(value);
        } catch (DateTimeParseException e) {
            throw new InvalidDateTimeException("Event date and time must look like 2027-01-31T19:00!");
        }
    }
}
