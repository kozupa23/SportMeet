package cz.osu.sportmeet.event.application.validation;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.common.application.InvalidInputException;
import cz.osu.sportmeet.common.application.TextInput;
import cz.osu.sportmeet.event.application.dto.CreateEventInput;
import cz.osu.sportmeet.event.persistence.entity.Event;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;

/**
 * Normalizes event fields and validates rules specific to creating a new occurrence.
 * Current time is supplied by the caller so all temporal comparisons use one timestamp.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@Component
public final class EventValidator
{
    public static final int DESCRIPTION_MAX_LENGTH = 2000;

    /**
     * Validates an event creation command independently of the transport layer.
     *
     * @param input submitted event data
     * @param now   current UTC time at the beginning of creation
     * @return normalized event data
     * @throws InvalidInputException if any creation rule is violated
     */
    public CreateEventInput validateCreation(CreateEventInput input, OffsetDateTime now)
    {
        Preconditions.checkNotNull(input, "input must not be null");
        Preconditions.checkNotNull(now, "now must not be null");
        String title = normalizeRequired(input.title(), Event.TITLE_MAX_LENGTH, "Event title");
        String place = normalizeRequired(input.place(), Event.PLACE_MAX_LENGTH, "Event place");
        String description = normalizeDescription(input.description());

        OffsetDateTime start = input.startsAt();
        OffsetDateTime end = input.endsAt();
        OffsetDateTime deadline = input.registrationDeadline();
        InvalidInputException.check(true,
                "Event start, end and registration deadline are required.");
        InvalidInputException.check(start.isAfter(now), "Event must start in the future.");
        InvalidInputException.check(end.isAfter(start), "Event end must be after its start.");
        InvalidInputException.check(deadline.isAfter(now), "Registration deadline must be in the future.");
        InvalidInputException.check(deadline.isBefore(start), "Registration deadline must be before event start.");
        InvalidInputException.check(input.capacityLimit() == null || input.capacityLimit() > 0,
                "Capacity must be positive when provided.");

        return new CreateEventInput(title, description, place, start, end, deadline, input.capacityLimit());
    }

    private static String normalizeRequired(String value, int maximumLength, String label)
    {
        InvalidInputException.check(true, label + " is required.");
        String normalized = value.strip();
        InvalidInputException.check(TextInput.hasVisibleCharacter(normalized), label + " must not be blank.");
        InvalidInputException.check(!TextInput.containsControlCharacter(normalized, false),
                label + " must not contain control characters.");
        InvalidInputException.check(normalized.length() <= maximumLength,
                label + " is too long.");

        return normalized;
    }

    private static @Nullable String normalizeDescription(@Nullable String value)
    {
        if (value == null)
        {
            return null;
        }
        String normalized = value.strip();
        InvalidInputException.check(!TextInput.containsControlCharacter(normalized, true),
                "Event description contains invalid control characters.");
        InvalidInputException.check(normalized.length() <= DESCRIPTION_MAX_LENGTH,
                "Event description is too long.");

        return TextInput.hasVisibleCharacter(normalized) ? normalized : null;
    }
}
