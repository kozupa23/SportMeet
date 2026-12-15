package cz.osu.sportmeet.group.domain.event;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.common.persistence.DataInfoObjectType;
import cz.osu.sportmeet.group.domain.GroupHistoryAttribute;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.time.OffsetDateTime;

/**
 * Domain event raised whenever a tracked attribute of a membership changes.
 * Published synchronously by Spring Data when the membership is saved, so listeners run
 * inside the same transaction as the change.
 *
 * @param groupId       identifier of the group the membership belongs to
 * @param membershipId  identifier of the changed membership
 * @param memberUserId  identifier of the affected member
 * @param attribute     changed membership attribute
 * @param oldValue      previous value, or null if there was none
 * @param newValue      new value, or null if it was removed
 * @param changedBy     identifier of the acting user; null for SYSTEM
 * @param changedByType category of the actor
 * @param changedAt     time of the change
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record MembershipChanged(
        Long groupId,
        Long membershipId,
        Long memberUserId,
        GroupHistoryAttribute attribute,
        @Nullable String oldValue,
        @Nullable String newValue,
        @Nullable Long changedBy,
        DataInfoObjectType changedByType,
        OffsetDateTime changedAt)
{
    /**
     * Validates the event.
     *
     * @param groupId       identifier of the group
     * @param membershipId  identifier of the changed membership
     * @param memberUserId  identifier of the affected member
     * @param attribute     changed membership attribute
     * @param oldValue      previous value
     * @param newValue      new value
     * @param changedBy     acting user
     * @param changedByType category of the actor
     * @param changedAt     time of the change
     */
    public MembershipChanged
    {
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(membershipId, "membershipId must not be null");
        Preconditions.checkNotNull(memberUserId, "memberUserId must not be null");
        Preconditions.checkNotNull(attribute, "attribute must not be null");
        Preconditions.checkNotNull(changedByType, "changedByType must not be null");
        Preconditions.checkNotNull(changedAt, "changedAt must not be null");
        changedByType.validateActorId(changedBy);
        Preconditions.checkArgument(attribute.concernsMember(),
                "Group attribute changes are not changes of a membership");
    }
}
