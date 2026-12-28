package cz.osu.sportmeet.event.application;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.event.api.access.EventLookupFacade;
import cz.osu.sportmeet.event.api.access.EventSummary;
import cz.osu.sportmeet.event.persistence.repository.EventRepository;
import org.jspecify.annotations.NullMarked;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Reads events for other modules without changing anything.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@Service
public class EventLookupFacadeImpl implements EventLookupFacade
{
    private final EventRepository eventRepository;

    /**
     * Creates the lookup facade.
     *
     * @param eventRepository event persistence
     */
    public EventLookupFacadeImpl(EventRepository eventRepository)
    {
        this.eventRepository = Preconditions.checkNotNull(eventRepository, "eventRepository must not be null");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public Optional<EventSummary> findValidEvent(Long groupId, Long eventId)
    {
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(eventId, "eventId must not be null");

        return eventRepository.findByIdAndGroupIdAndValidTrue(eventId, groupId)
                .map(event -> new EventSummary(event.getId(), event.getTitle()));
    }
}
