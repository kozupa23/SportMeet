package cz.osu.sportmeet.group.persistence.entity;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.common.persistence.DataInfo;
import cz.osu.sportmeet.common.persistence.DataInfoObjectType;
import cz.osu.sportmeet.common.persistence.MainDatabaseEntity;
import cz.osu.sportmeet.group.domain.GroupHistoryAttribute;
import cz.osu.sportmeet.group.domain.MembershipRole;
import cz.osu.sportmeet.group.domain.MembershipStatus;
import cz.osu.sportmeet.group.domain.event.MembershipChanged;
import cz.osu.sportmeet.group.persistence.schema.MembershipSchema;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.AfterDomainEventPublication;
import org.springframework.data.domain.DomainEvents;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Membership of a user in a sports group. The join time is the creation time in {@link DataInfo}.
 * Ended memberships are kept as history; the user is referenced only by ID because users belong to the user module.
 * <p>
 * Membership changes are recorded in the group history only when the membership is passed to a repository
 * {@code save*} method, because Spring Data publishes the pending domain events only then; future operations
 * (ending a membership, changing a role) must save through the repository and not rely on dirty checking.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = MembershipSchema.TABLE_NAME)
public class Membership implements MainDatabaseEntity
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = MembershipSchema.ID, nullable = false, updatable = false)
    @Getter(AccessLevel.NONE)
    private @Nullable Long id;

    @Column(name = MembershipSchema.GROUP_ID, nullable = false, updatable = false)
    private Long groupId;

    @Column(name = MembershipSchema.USER_ID, nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = MembershipSchema.ROLE, nullable = false, length = 32)
    private MembershipRole role;

    @Enumerated(EnumType.STRING)
    @Column(name = MembershipSchema.STATUS, nullable = false, length = 32)
    private MembershipStatus status;

    @Column(name = MembershipSchema.ENDED_AT)
    private @Nullable OffsetDateTime endedAt;

    @Column(name = MembershipSchema.VALID, nullable = false)
    private boolean valid;

    @Embedded
    private DataInfo dataInfo;

    @Version
    @Column(name = MembershipSchema.VERSION, nullable = false)
    private @Nullable Long version;

    @Transient
    @Getter(AccessLevel.NONE)
    private final List<PendingChange> pendingChanges = new ArrayList<>();

    /**
     * Creates the active {@code OWNER} membership of the user who founded the group.
     * The founder is also recorded as the creator of the membership.
     *
     * @param groupId   identifier of the already persisted group
     * @param userId    identifier of the founding user
     * @param createdAt time the group was founded
     * @return new active owner membership
     */
    public static Membership owner(Long groupId, Long userId, OffsetDateTime createdAt)
    {
        return create(groupId, userId, MembershipRole.OWNER, userId, createdAt);
    }

    /**
     * Creates the active {@code MEMBER} membership of a user added to the group by another user.
     *
     * @param groupId   identifier of the group
     * @param userId    identifier of the added user
     * @param addedBy   identifier of the user who added the member
     * @param createdAt time the member was added
     * @return new active member membership
     */
    public static Membership member(Long groupId, Long userId, Long addedBy, OffsetDateTime createdAt)
    {
        Preconditions.checkNotNull(addedBy, "addedBy must not be null");

        return create(groupId, userId, MembershipRole.MEMBER, addedBy, createdAt);
    }

    /**
     * Ends an active membership. The row is kept as history; the role stays unchanged.
     * All checks run before any state is changed, so a rejected call leaves the membership untouched.
     * The refusal to end an {@code OWNER} membership is a safety net for the invariant that a group always has
     * an owner; the database does not guard against a group with no owner.
     *
     * @param endedAt time the membership ended
     * @param endedBy identifier of the user who removed the member
     * @throws IllegalStateException    if the membership is not active or has the {@code OWNER} role
     * @throws IllegalArgumentException if {@code endedAt} precedes the creation time
     */
    public void end(OffsetDateTime endedAt, Long endedBy)
    {
        Preconditions.checkNotNull(endedAt, "endedAt must not be null");
        Preconditions.checkNotNull(endedBy, "endedBy must not be null");
        Preconditions.checkState(status == MembershipStatus.ACTIVE, "Only an active membership can be ended");
        Preconditions.checkState(role != MembershipRole.OWNER, "An owner membership cannot be ended");

        dataInfo.markModified(endedAt, endedBy, DataInfoObjectType.USER);
        status = MembershipStatus.ENDED;
        this.endedAt = endedAt;
        registerChange(GroupHistoryAttribute.MEMBERSHIP_STATUS, MembershipStatus.ACTIVE.name(),
                MembershipStatus.ENDED.name(), endedBy, endedAt);
    }

    /**
     * Returns events registered since the last publication.
     * Invoked by Spring Data after {@code save*}, when the database has already assigned the membership ID that
     * the events carry; therefore the events are built here and not when the change is registered.
     *
     * @return immutable snapshot of pending events
     * @throws IllegalStateException if the membership has not been persisted yet
     */
    @DomainEvents
    public List<MembershipChanged> getDomainEvents()
    {
        Long membershipId = getId();

        return pendingChanges.stream()
                .map(change -> new MembershipChanged(groupId, membershipId, userId, change.attribute(),
                        change.oldValue(), change.newValue(), change.changedBy(), DataInfoObjectType.USER,
                        change.changedAt()))
                .toList();
    }

    /**
     * Discards events after Spring Data has published them.
     */
    @AfterDomainEventPublication
    void clearDomainEvents()
    {
        pendingChanges.clear();
    }

    private static Membership create(Long groupId, Long userId, MembershipRole role, Long createdBy,
                                     OffsetDateTime createdAt)
    {
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(userId, "userId must not be null");
        Preconditions.checkNotNull(createdAt, "createdAt must not be null");

        Membership membership = new Membership();
        membership.groupId = groupId;
        membership.userId = userId;
        membership.role = role;
        membership.status = MembershipStatus.ACTIVE;
        membership.valid = true;
        membership.dataInfo = DataInfo.forCreation(createdAt, createdBy, DataInfoObjectType.USER);
        membership.registerChange(GroupHistoryAttribute.MEMBERSHIP_STATUS, null, MembershipStatus.ACTIVE.name(),
                createdBy, createdAt);
        membership.registerChange(GroupHistoryAttribute.MEMBERSHIP_ROLE, null, role.name(), createdBy,
                createdAt);

        return membership;
    }

    private void registerChange(GroupHistoryAttribute attribute, @Nullable String oldValue, String newValue,
                                Long changedBy, OffsetDateTime changedAt)
    {
        pendingChanges.add(new PendingChange(attribute, oldValue, newValue, changedBy, changedAt));
    }

    /**
     * Returns the database-generated primary key.
     *
     * @return persisted membership identifier
     * @throws IllegalStateException before persistence assigns an ID
     */
    @Override
    public Long getId()
    {
        Preconditions.checkState(id != null, "Membership ID has not been generated yet");

        return id;
    }

    /**
     * Membership change waiting for publication; the membership ID is added when the event is built.
     */
    private record PendingChange(GroupHistoryAttribute attribute, @Nullable String oldValue, String newValue,
                                 Long changedBy, OffsetDateTime changedAt)
    {
    }
}
