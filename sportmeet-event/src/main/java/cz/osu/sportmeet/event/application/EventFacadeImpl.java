package cz.osu.sportmeet.event.application;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.event.application.dto.CreateEventInput;
import cz.osu.sportmeet.event.application.dto.CreatedEvent;
import cz.osu.sportmeet.event.application.validation.EventValidator;
import cz.osu.sportmeet.event.persistence.entity.Event;
import cz.osu.sportmeet.event.persistence.repository.EventRepository;
import cz.osu.sportmeet.group.api.access.GroupEventAccessFacade;
import org.jspecify.annotations.NullMarked;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Orchestrates event creation with authorization and persistence in one transaction.
 * The group module registers an optimistic group-version increment so concurrent
 * membership or group changes invalidate the transaction instead of allowing stale permissions.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@Service
public class EventFacadeImpl implements EventFacade
{
    private final EventRepository eventRepository;
    private final GroupEventAccessFacade groupAccess;
    private final EventValidator validator;

    /**
     * Creates the event application facade.
     *
     * @param eventRepository event persistence
     * @param groupAccess     group-module authorization contract
     * @param validator       input normalizer and validator
     */
    public EventFacadeImpl(EventRepository eventRepository, GroupEventAccessFacade groupAccess,
                           EventValidator validator)
    {
        this.eventRepository = Preconditions.checkNotNull(eventRepository, "eventRepository must not be null");
        this.groupAccess = Preconditions.checkNotNull(groupAccess, "groupAccess must not be null");
        this.validator = Preconditions.checkNotNull(validator, "validator must not be null");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public CreatedEvent createEvent(String login, Long groupId, CreateEventInput input)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(input, "input must not be null");

        Long authorId = groupAccess.requireEventCreationPermission(login, groupId);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        CreateEventInput valid = validator.validateCreation(input, now);
        Event event = Event.create(groupId, authorId, valid.title(), valid.description(), valid.place(),
                valid.startsAt(), valid.endsAt(), valid.registrationDeadline(), valid.capacityLimit(), now);
        Event stored = eventRepository.save(event);

        return new CreatedEvent(stored.getId(), stored.getGroupId(), stored.getAuthorId(), stored.getTitle(),
                stored.getDescription(), stored.getPlace(), stored.getStartsAt(), stored.getEndsAt(),
                stored.getRegistrationDeadline(), stored.getCapacityLimit(), stored.getStatus());
    }
}
