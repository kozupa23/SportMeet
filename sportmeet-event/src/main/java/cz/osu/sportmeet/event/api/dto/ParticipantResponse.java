package cz.osu.sportmeet.event.api.dto;

import com.google.common.base.Preconditions;
import org.jspecify.annotations.NullMarked;

/**
 * Attendance data for an authorized event operation.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public record ParticipantResponse(Long userId, String displayName)
{
    /**
     * Validates required data.
     */
    public ParticipantResponse
    {
        Preconditions.checkNotNull(userId, "userId must not be null");
        Preconditions.checkNotNull(displayName, "displayName must not be null");
    }
}
