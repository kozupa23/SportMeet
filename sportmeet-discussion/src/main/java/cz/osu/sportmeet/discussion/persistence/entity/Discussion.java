package cz.osu.sportmeet.discussion.persistence.entity;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.common.persistence.DataInfo;
import cz.osu.sportmeet.common.persistence.DataInfoObjectType;
import cz.osu.sportmeet.common.persistence.MainDatabaseEntity;
import cz.osu.sportmeet.discussion.persistence.schema.DiscussionSchema;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.time.OffsetDateTime;

/**
 * Discussion belonging to exactly one group or one event.
 * The owner is stored as an identifier to preserve Maven module boundaries.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = DiscussionSchema.TABLE_NAME)
public class Discussion implements MainDatabaseEntity
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = DiscussionSchema.ID, nullable = false, updatable = false)
    @Getter(AccessLevel.NONE)
    private @Nullable Long id;

    @Column(name = DiscussionSchema.GROUP_ID, updatable = false)
    private @Nullable Long groupId;

    @Column(name = DiscussionSchema.EVENT_ID, updatable = false)
    private @Nullable Long eventId;

    @Column(name = DiscussionSchema.VALID, nullable = false)
    private boolean valid;

    @Embedded
    private DataInfo dataInfo;

    @Version
    @Column(name = DiscussionSchema.VERSION, nullable = false)
    private @Nullable Long version;

    private Discussion(@Nullable Long groupId, @Nullable Long eventId, DataInfo dataInfo)
    {
        this.groupId = groupId;
        this.eventId = eventId;
        this.valid = true;
        this.dataInfo = dataInfo;
    }

    /**
     * Creates the valid discussion of a group.
     *
     * @param groupId   owning group
     * @param creatorId identifier of the user who created the discussion
     * @param createdAt creation time
     * @return new, not yet persisted discussion
     * @author Radek Smiga
     * @since 0.1.0
     */
    public static Discussion forGroup(Long groupId, Long creatorId, OffsetDateTime createdAt)
    {
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(creatorId, "creatorId must not be null");
        Preconditions.checkNotNull(createdAt, "createdAt must not be null");

        return new Discussion(groupId, null,
                DataInfo.forCreation(createdAt, creatorId, DataInfoObjectType.USER));
    }

    /**
     * Creates the valid discussion of an event.
     *
     * @param eventId   owning event
     * @param creatorId identifier of the user who created the discussion
     * @param createdAt creation time
     * @return new, not yet persisted discussion
     * @author Radek Smiga
     * @since 0.1.0
     */
    public static Discussion forEvent(Long eventId, Long creatorId, OffsetDateTime createdAt)
    {
        Preconditions.checkNotNull(eventId, "eventId must not be null");
        Preconditions.checkNotNull(creatorId, "creatorId must not be null");
        Preconditions.checkNotNull(createdAt, "createdAt must not be null");

        return new Discussion(null, eventId,
                DataInfo.forCreation(createdAt, creatorId, DataInfoObjectType.USER));
    }

    /**
     * Returns the generated discussion identifier.
     *
     * @return persisted identifier
     * @throws IllegalStateException when the discussion is not persisted
     */
    @Override
    public Long getId()
    {
        Preconditions.checkState(id != null, "Discussion ID has not been generated yet");

        return id;
    }
}
