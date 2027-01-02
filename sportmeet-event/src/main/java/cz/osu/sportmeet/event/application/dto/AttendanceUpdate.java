package cz.osu.sportmeet.event.application.dto;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.event.domain.AttendanceResponse;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.time.OffsetDateTime;

/**
 * Attendance data for an authorized event operation.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public record AttendanceUpdate(Long eventId, AttendanceResponse response, OffsetDateTime respondedAt, long totalGoing,
                               @Nullable Integer capacityLimit)
{
    /**
     * Validates required data.
     */
    public AttendanceUpdate
    {
        Preconditions.checkNotNull(eventId, "eventId must not be null");
        Preconditions.checkNotNull(response, "response must not be null");
        Preconditions.checkNotNull(respondedAt, "respondedAt must not be null");
    }
}
