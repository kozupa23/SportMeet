package cz.osu.sportmeet.group.api.lifecycle;

import com.google.common.base.Preconditions;
import org.jspecify.annotations.NullMarked;

import java.time.OffsetDateTime;

/**
 * Signals a membership ending inside its owning transaction.
 *
 * @param groupId group identifier
 * @param userId  former member
 * @param endedAt effective end time
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public record GroupMembershipEnded(Long groupId, Long userId, OffsetDateTime endedAt)
{
    /**
     * Validates the event identifiers and time.
     */
    public GroupMembershipEnded
    {
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(userId, "userId must not be null");
        Preconditions.checkNotNull(endedAt, "endedAt must not be null");
    }
}
