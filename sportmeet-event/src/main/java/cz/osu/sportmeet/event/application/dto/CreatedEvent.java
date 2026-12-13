package cz.osu.sportmeet.event.application.dto;

import cz.osu.sportmeet.event.domain.EventStatus;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.time.OffsetDateTime;

/**
 * Result of creating an event, independent of persistence mappings.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public record CreatedEvent(Long id, Long groupId, Long authorId, String title,
                           @Nullable String description, String place, OffsetDateTime startsAt,
                           OffsetDateTime endsAt, OffsetDateTime registrationDeadline,
                           @Nullable Integer capacityLimit, EventStatus status)
{
}
