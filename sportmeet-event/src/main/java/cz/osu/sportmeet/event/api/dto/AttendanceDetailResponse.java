package cz.osu.sportmeet.event.api.dto;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.event.domain.AttendanceResponse;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Attendance data for an authorized event operation.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public record AttendanceDetailResponse(Long eventId, @Nullable AttendanceResponse myResponse,
                                       @Nullable OffsetDateTime myRespondedAt, long totalGoing, @Nullable Integer capacityLimit,
                                       List<ParticipantResponse> participants)
{
    /**
     * Validates required data.
     */
    public AttendanceDetailResponse
    {
        Preconditions.checkNotNull(eventId, "eventId must not be null");
        Preconditions.checkNotNull(participants, "participants must not be null");
        participants = List.copyOf(participants);
    }
}
