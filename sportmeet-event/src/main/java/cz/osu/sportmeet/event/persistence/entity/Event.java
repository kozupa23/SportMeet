package cz.osu.sportmeet.event.persistence.entity;

import com.google.common.base.Preconditions;
import com.google.common.base.Strings;
import cz.osu.sportmeet.common.persistence.DataInfo;
import cz.osu.sportmeet.common.persistence.DataInfoObjectType;
import cz.osu.sportmeet.common.persistence.MainDatabaseEntity;
import cz.osu.sportmeet.event.domain.EventStatus;
import cz.osu.sportmeet.event.persistence.schema.EventSchema;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
 * A single scheduled occurrence of a sports event belonging to one group.
 * Group and author are stored as identifiers to preserve Maven module boundaries.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = EventSchema.TABLE_NAME)
public class Event implements MainDatabaseEntity
{
    public static final int TITLE_MAX_LENGTH = 150;
    public static final int PLACE_MAX_LENGTH = 255;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = EventSchema.ID, nullable = false, updatable = false)
    @Getter(AccessLevel.NONE)
    private @Nullable Long id;

    @Column(name = EventSchema.GROUP_ID, nullable = false, updatable = false)
    private Long groupId;

    @Column(name = EventSchema.AUTHOR_ID, nullable = false, updatable = false)
    private Long authorId;

    @Column(name = EventSchema.TITLE, nullable = false, length = TITLE_MAX_LENGTH)
    private String title;

    @Column(name = EventSchema.DESCRIPTION, columnDefinition = "TEXT")
    private @Nullable String description;

    @Column(name = EventSchema.PLACE, nullable = false)
    private String place;

    @Column(name = EventSchema.STARTS_AT, nullable = false)
    private OffsetDateTime startsAt;

    @Column(name = EventSchema.ENDS_AT, nullable = false)
    private OffsetDateTime endsAt;

    @Column(name = EventSchema.REGISTRATION_DEADLINE, nullable = false)
    private OffsetDateTime registrationDeadline;

    @Column(name = EventSchema.CAPACITY_LIMIT)
    private @Nullable Integer capacityLimit;

    @Enumerated(EnumType.STRING)
    @Column(name = EventSchema.STATUS, nullable = false, length = 32)
    private EventStatus status;

    @Column(name = EventSchema.CANCELLED_AT)
    private @Nullable OffsetDateTime cancelledAt;

    @Column(name = EventSchema.COMPLETED_AT)
    private @Nullable OffsetDateTime completedAt;

    @Column(name = EventSchema.VALID, nullable = false)
    private boolean valid;

    @Embedded
    private DataInfo dataInfo;

    @Version
    @Column(name = EventSchema.VERSION, nullable = false)
    private @Nullable Long version;

    /**
     * Initializes a planned event using validated input.
     *
     * @param groupId              organizing group
     * @param authorId             creator and organizer
     * @param title                normalized event title
     * @param description          optional description
     * @param place                normalized venue
     * @param startsAt             start instant
     * @param endsAt               end instant
     * @param registrationDeadline registration deadline
     * @param capacityLimit        optional positive participant limit
     * @param createdAt            creation timestamp
     * @return new event awaiting persistence
     */
    public static Event create(Long groupId, Long authorId, String title, @Nullable String description,
                               String place, OffsetDateTime startsAt, OffsetDateTime endsAt,
                               OffsetDateTime registrationDeadline, @Nullable Integer capacityLimit,
                               OffsetDateTime createdAt)
    {
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(authorId, "authorId must not be null");
        Preconditions.checkArgument(!Strings.isNullOrEmpty(title) && title.length() <= TITLE_MAX_LENGTH,
                "title must be valid");
        Preconditions.checkArgument(!Strings.isNullOrEmpty(place) && place.length() <= PLACE_MAX_LENGTH,
                "place must be valid");
        Preconditions.checkNotNull(startsAt, "startsAt must not be null");
        Preconditions.checkNotNull(endsAt, "endsAt must not be null");
        Preconditions.checkNotNull(registrationDeadline, "registrationDeadline must not be null");
        Preconditions.checkNotNull(createdAt, "createdAt must not be null");
        Preconditions.checkArgument(endsAt.isAfter(startsAt), "end must follow start");
        Preconditions.checkArgument(registrationDeadline.isBefore(startsAt), "deadline must precede start");
        Preconditions.checkArgument(capacityLimit == null || capacityLimit > 0, "capacity must be positive");

        Event event = new Event();
        event.groupId = groupId;
        event.authorId = authorId;
        event.title = title;
        event.description = description;
        event.place = place;
        event.startsAt = startsAt;
        event.endsAt = endsAt;
        event.registrationDeadline = registrationDeadline;
        event.capacityLimit = capacityLimit;
        event.status = EventStatus.PLANNED;
        event.valid = true;
        event.dataInfo = DataInfo.forCreation(createdAt, authorId, DataInfoObjectType.USER);

        return event;
    }

    /**
     * Returns the generated event identifier.
     *
     * @return persisted identifier
     * @throws IllegalStateException when the event is not persisted
     */
    @Override
    public Long getId()
    {
        Preconditions.checkState(id != null, "Event ID has not been generated yet");

        return id;
    }
}
