package cz.osu.sportmeet.event.application.dto;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.time.OffsetDateTime;

/**
 * Application input for creating one non-recurring event.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public record CreateEventInput(String title, @Nullable String description, String place,
                               OffsetDateTime startsAt, OffsetDateTime endsAt,
                               OffsetDateTime registrationDeadline, @Nullable Integer capacityLimit)
{
}
