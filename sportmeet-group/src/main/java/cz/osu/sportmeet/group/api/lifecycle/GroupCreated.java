package cz.osu.sportmeet.group.api.lifecycle;

import com.google.common.base.Preconditions;
import org.jspecify.annotations.NullMarked;

import java.time.OffsetDateTime;

/**
 * A group has been created together with the membership of its owner. It is published synchronously inside the
 * transaction that creates the group, so the group is not committed yet. Every path creating a group must publish
 * it. An exception thrown by a listener cancels the creation.
 *
 * @param groupId   identifier of the created group
 * @param creatorId identifier of the user who created the group
 * @param createdAt creation time of the group
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record GroupCreated(Long groupId, Long creatorId, OffsetDateTime createdAt)
{
    /**
     * Checks that all values were provided.
     *
     * @author Radek Smiga
     * @since 0.1.0
     */
    public GroupCreated
    {
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(creatorId, "creatorId must not be null");
        Preconditions.checkNotNull(createdAt, "createdAt must not be null");
    }
}
