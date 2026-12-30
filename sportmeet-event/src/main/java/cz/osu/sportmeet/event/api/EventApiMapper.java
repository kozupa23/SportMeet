package cz.osu.sportmeet.event.api;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.event.api.dto.CreateEventRequest;
import cz.osu.sportmeet.event.api.dto.EventAuthorResponse;
import cz.osu.sportmeet.event.api.dto.EventDetailResponse;
import cz.osu.sportmeet.event.api.dto.EventResponse;
import cz.osu.sportmeet.event.application.dto.CreateEventInput;
import cz.osu.sportmeet.event.application.dto.CreatedEvent;
import cz.osu.sportmeet.event.application.dto.EventDetail;
import org.jspecify.annotations.NullMarked;

import java.time.ZoneOffset;

/**
 * Maps event REST transport types to and from application contracts.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
public final class EventApiMapper
{
    private EventApiMapper()
    {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Converts a validated request to an application input.
     *
     * @param request validated HTTP payload
     * @return application input
     */
    public static CreateEventInput toInput(CreateEventRequest request)
    {
        Preconditions.checkNotNull(request, "request must not be null");

        return new CreateEventInput(request.title(), request.description(), request.place(), request.startsAt(),
                request.endsAt(), request.registrationDeadline(), request.capacityLimit());
    }

    /**
     * Converts the application result into a REST response.
     *
     * @param event created event
     * @return HTTP response data
     */
    public static EventResponse toResponse(CreatedEvent event)
    {
        Preconditions.checkNotNull(event, "event must not be null");

        return new EventResponse(event.id(), event.groupId(), event.authorId(), event.title(), event.description(),
                event.place(), event.startsAt(), event.endsAt(), event.registrationDeadline(),
                event.capacityLimit(), event.status());
    }

    /**
     * Maps the current detail to its REST representation with UTC timestamps.
     *
     * @param event current event detail
     * @return HTTP response data
     */
    public static EventDetailResponse toResponse(EventDetail event)
    {
        Preconditions.checkNotNull(event, "event must not be null");

        return new EventDetailResponse(event.id(), event.groupId(), new EventAuthorResponse(event.author().id(), event.author().displayName()),
                event.title(), event.description(), event.place(), event.startsAt().withOffsetSameInstant(ZoneOffset.UTC),
                event.endsAt().withOffsetSameInstant(ZoneOffset.UTC), event.registrationDeadline().withOffsetSameInstant(ZoneOffset.UTC),
                event.capacityLimit(), event.status(), event.cancelledAt() == null ? null : event.cancelledAt().withOffsetSameInstant(ZoneOffset.UTC),
                event.completedAt() == null ? null : event.completedAt().withOffsetSameInstant(ZoneOffset.UTC), event.version());
    }
}
