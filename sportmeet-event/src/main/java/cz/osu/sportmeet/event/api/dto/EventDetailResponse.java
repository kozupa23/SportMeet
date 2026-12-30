package cz.osu.sportmeet.event.api.dto;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.event.domain.EventStatus;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.time.OffsetDateTime;

/**
 * Current detail of a single sports event.
 *
 * @param id                   event identifier
 * @param groupId              group identifier
 * @param author               original author
 * @param title                event title
 * @param description          optional description
 * @param place                event location
 * @param startsAt             start time
 * @param endsAt               end time
 * @param registrationDeadline registration deadline
 * @param capacityLimit        maximum capacity or null for unlimited
 * @param status               stored status
 * @param cancelledAt          optional cancellation time
 * @param completedAt          optional completion time
 * @param version              persisted version
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public record EventDetailResponse(Long id,
                                  Long groupId,
                                  EventAuthorResponse author,
                                  String title,
                                  @Nullable String description,
                                  String place,
                                  OffsetDateTime startsAt,
                                  OffsetDateTime endsAt,
                                  OffsetDateTime registrationDeadline,
                                  @Nullable Integer capacityLimit,
                                  EventStatus status,
                                  @Nullable OffsetDateTime cancelledAt,
                                  @Nullable OffsetDateTime completedAt,
                                  Long version)
{
    /**
     * Validates required values.
     *
     * @param id                   event identifier
     * @param groupId              group identifier
     * @param author               original author
     * @param title                event title
     * @param description          optional description
     * @param place                event location
     * @param startsAt             start time
     * @param endsAt               end time
     * @param registrationDeadline registration deadline
     * @param capacityLimit        maximum capacity or null for unlimited
     * @param status               stored status
     * @param cancelledAt          optional cancellation time
     * @param completedAt          optional completion time
     * @param version              persisted version
     */
    public EventDetailResponse
    {
        Preconditions.checkNotNull(id, "id must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(author, "author must not be null");
        Preconditions.checkNotNull(title, "title must not be null");
        Preconditions.checkNotNull(place, "place must not be null");
        Preconditions.checkNotNull(startsAt, "startsAt must not be null");
        Preconditions.checkNotNull(endsAt, "endsAt must not be null");
        Preconditions.checkNotNull(registrationDeadline, "registrationDeadline must not be null");
        Preconditions.checkNotNull(status, "status must not be null");
        Preconditions.checkNotNull(version, "version must not be null");
    }
}
