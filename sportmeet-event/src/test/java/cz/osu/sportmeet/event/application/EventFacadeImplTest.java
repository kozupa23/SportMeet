package cz.osu.sportmeet.event.application;

import cz.osu.sportmeet.event.application.dto.CreateEventInput;
import cz.osu.sportmeet.event.application.dto.CreatedEvent;
import cz.osu.sportmeet.event.application.validation.EventValidator;
import cz.osu.sportmeet.event.domain.EventStatus;
import cz.osu.sportmeet.event.persistence.entity.Event;
import cz.osu.sportmeet.event.persistence.repository.EventRepository;
import cz.osu.sportmeet.group.api.access.GroupEventAccessFacade;
import cz.osu.sportmeet.user.api.lookup.UserLookupFacade;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies event creation orchestration without starting the application context.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
class EventFacadeImplTest
{
    @Test
    void createsEventOnlyWithGroupAuthorization()
    {
        EventRepository repository = mock(EventRepository.class);
        GroupEventAccessFacade access = mock(GroupEventAccessFacade.class);
        when(access.requireEventCreationPermission("organizer", 42L)).thenReturn(17L);
        when(repository.save(any(Event.class))).thenAnswer(invocation ->
        {
            Event event = invocation.getArgument(0);
            var field = Event.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(event, 100L);
            return event;
        });
        EventFacade facade = new EventFacadeImpl(repository, access, new EventValidator(), mock(UserLookupFacade.class));
        OffsetDateTime tomorrow = OffsetDateTime.now(ZoneOffset.UTC).plusDays(2);

        CreatedEvent created = facade.createEvent("organizer", 42L,
                new CreateEventInput("Florbal", null, "Hall", tomorrow, tomorrow.plusHours(2),
                        tomorrow.minusDays(1), null));

        assertThat(created.id()).isEqualTo(100L);
        assertThat(created.groupId()).isEqualTo(42L);
        assertThat(created.authorId()).isEqualTo(17L);
        assertThat(created.status()).isEqualTo(EventStatus.PLANNED);
        assertThat(created.capacityLimit()).isNull();
        verify(access).requireEventCreationPermission("organizer", 42L);
        verify(repository).save(any(Event.class));
    }
}
