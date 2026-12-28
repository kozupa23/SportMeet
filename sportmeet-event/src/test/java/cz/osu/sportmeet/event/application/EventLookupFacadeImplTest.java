package cz.osu.sportmeet.event.application;

import cz.osu.sportmeet.event.api.access.EventLookupFacade;
import cz.osu.sportmeet.event.api.access.EventSummary;
import cz.osu.sportmeet.event.persistence.entity.Event;
import cz.osu.sportmeet.event.persistence.repository.EventRepository;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Verifies the read-only event lookup without Spring or database.
 * Filtering of invalid events and events of other groups is done by the repository query.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class EventLookupFacadeImplTest
{
    private static final long GROUP_ID = 3L;
    private static final long EVENT_ID = 11L;

    private final EventRepository events = mock(EventRepository.class);
    private final EventLookupFacade facade = new EventLookupFacadeImpl(events);

    @Test
    void returnsSummaryOfValidEventInGroup()
    {
        Event event = mock(Event.class);
        when(event.getId()).thenReturn(EVENT_ID);
        when(event.getTitle()).thenReturn("Florbal");
        when(events.findByIdAndGroupIdAndValidTrue(EVENT_ID, GROUP_ID)).thenReturn(Optional.of(event));

        assertThat(facade.findValidEvent(GROUP_ID, EVENT_ID)).contains(new EventSummary(EVENT_ID, "Florbal"));
    }

    @Test
    void returnsEmptyForUnknownEvent()
    {
        when(events.findByIdAndGroupIdAndValidTrue(EVENT_ID, GROUP_ID)).thenReturn(Optional.empty());

        assertThat(facade.findValidEvent(GROUP_ID, EVENT_ID)).isEmpty();
    }
}
