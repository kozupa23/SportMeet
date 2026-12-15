package cz.osu.sportmeet.group.persistence.entity;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.common.persistence.DataInfoObjectType;
import cz.osu.sportmeet.group.domain.GroupHistoryAttribute;
import cz.osu.sportmeet.group.persistence.schema.GroupHistorySchema;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.time.OffsetDateTime;

/**
 * Immutable entry of the group change history; once stored it is never updated (UC-04 SR-04-06).
 * Group attribute changes have no affected member; membership changes (such as joining) identify the member
 * and the membership. Entries stored before the membership was recorded may have no membership.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Immutable
@Table(name = GroupHistorySchema.TABLE_NAME)
public class GroupHistory
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = GroupHistorySchema.ID, nullable = false, updatable = false)
    private @Nullable Long id;

    @Column(name = GroupHistorySchema.GROUP_ID, nullable = false, updatable = false)
    private Long groupId;

    @Column(name = GroupHistorySchema.MEMBERSHIP_ID, updatable = false)
    private @Nullable Long membershipId;

    @Column(name = GroupHistorySchema.MEMBER_USER_ID, updatable = false)
    private @Nullable Long memberUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = GroupHistorySchema.ATTRIBUTE_NAME, nullable = false, length = 100, updatable = false)
    private GroupHistoryAttribute attributeName;

    @Column(name = GroupHistorySchema.OLD_VALUE, columnDefinition = "TEXT", updatable = false)
    private @Nullable String oldValue;

    @Column(name = GroupHistorySchema.NEW_VALUE, columnDefinition = "TEXT", updatable = false)
    private @Nullable String newValue;

    @Column(name = GroupHistorySchema.CHANGED_BY, updatable = false)
    private @Nullable Long changedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = GroupHistorySchema.CHANGED_BY_TYPE, nullable = false, length = 32, updatable = false)
    private DataInfoObjectType changedByType;

    @Column(name = GroupHistorySchema.CHANGED_AT, nullable = false, updatable = false)
    private OffsetDateTime changedAt;

    /**
     * Creates the history entry of one changed group attribute.
     * A USER actor requires an identifier, a SYSTEM actor must not have one.
     *
     * @param groupId       changed group
     * @param attribute     changed group attribute (not a membership attribute)
     * @param oldValue      previous value, or null
     * @param newValue      new value, or null
     * @param changedBy     acting user; null for SYSTEM
     * @param changedByType category of the actor
     * @param changedAt     time of the change
     * @return new history entry
     */
    public static GroupHistory ofGroupAttribute(Long groupId, GroupHistoryAttribute attribute,
                                                @Nullable String oldValue, @Nullable String newValue,
                                                @Nullable Long changedBy, DataInfoObjectType changedByType,
                                                OffsetDateTime changedAt)
    {
        Preconditions.checkNotNull(attribute, "attribute must not be null");
        Preconditions.checkArgument(!attribute.concernsMember(), "A membership change must identify the member");

        return create(groupId, null, null, attribute, oldValue, newValue, changedBy, changedByType, changedAt);
    }

    /**
     * Creates the history entry of one changed membership attribute.
     * A USER actor requires an identifier, a SYSTEM actor must not have one.
     *
     * @param groupId       group the membership belongs to
     * @param membershipId  changed membership
     * @param memberUserId  affected member
     * @param attribute     changed membership attribute
     * @param oldValue      previous value, or null
     * @param newValue      new value, or null
     * @param changedBy     acting user; null for SYSTEM
     * @param changedByType category of the actor
     * @param changedAt     time of the change
     * @return new history entry
     */
    public static GroupHistory ofMembershipAttribute(Long groupId, Long membershipId, Long memberUserId,
                                                     GroupHistoryAttribute attribute,
                                                     @Nullable String oldValue, @Nullable String newValue,
                                                     @Nullable Long changedBy, DataInfoObjectType changedByType,
                                                     OffsetDateTime changedAt)
    {
        Preconditions.checkNotNull(membershipId, "membershipId must not be null");
        Preconditions.checkNotNull(memberUserId, "memberUserId must not be null");
        Preconditions.checkNotNull(attribute, "attribute must not be null");
        Preconditions.checkArgument(attribute.concernsMember(), "A group attribute change has no affected member");

        return create(groupId, membershipId, memberUserId, attribute, oldValue, newValue, changedBy, changedByType,
                changedAt);
    }

    /**
     * Shared part of both factories: checks the remaining arguments and fills the entry.
     * The factories have already decided whether the attribute must identify a member.
     */
    private static GroupHistory create(Long groupId, @Nullable Long membershipId, @Nullable Long memberUserId,
                                       GroupHistoryAttribute attribute, @Nullable String oldValue, @Nullable String newValue,
                                       @Nullable Long changedBy, DataInfoObjectType changedByType,
                                       OffsetDateTime changedAt)
    {
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(changedByType, "changedByType must not be null");
        Preconditions.checkNotNull(changedAt, "changedAt must not be null");
        changedByType.validateActorId(changedBy);

        GroupHistory entry = new GroupHistory();
        entry.groupId = groupId;
        entry.membershipId = membershipId;
        entry.memberUserId = memberUserId;
        entry.attributeName = attribute;
        entry.oldValue = oldValue;
        entry.newValue = newValue;
        entry.changedBy = changedBy;
        entry.changedByType = changedByType;
        entry.changedAt = changedAt;

        return entry;
    }
}
