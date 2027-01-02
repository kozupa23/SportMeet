package cz.osu.sportmeet.event.api.dto;

import cz.osu.sportmeet.event.domain.AttendanceResponse;
import cz.osu.sportmeet.event.domain.EventStatus;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.time.OffsetDateTime;

/**
 * Summary of an event for a paginated overview.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public record EventSummaryResponse(Long id, Long groupId, String groupName, String title, String place, OffsetDateTime startsAt,
                                   OffsetDateTime endsAt, OffsetDateTime registrationDeadline, EventStatus status,
                                   @Nullable Integer capacityLimit,
                                   long totalGoing, @Nullable AttendanceResponse myResponse)
{
}
