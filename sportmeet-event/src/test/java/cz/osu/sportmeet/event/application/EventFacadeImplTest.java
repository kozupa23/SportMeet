package cz.osu.sportmeet.event.application;

import cz.osu.sportmeet.common.application.InvalidInputException;
import cz.osu.sportmeet.event.api.lifecycle.EventCreated;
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
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
        EventFacade facade = new EventFacadeImpl(repository, access, new EventValidator(),
                mock(UserLookupFacade.class), mock(ApplicationEventPublisher.class));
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

    @Test
    void publishesCreatedEventAfterSaving()
    {
        EventRepository repository = mock(EventRepository.class);
        GroupEventAccessFacade access = mock(GroupEventAccessFacade.class);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        when(access.requireEventCreationPermission("organizer", 42L)).thenReturn(17L);
        when(repository.save(any(Event.class))).thenAnswer(invocation ->
        {
            Event event = invocation.getArgument(0);
            var field = Event.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(event, 100L);
            return event;
        });
        EventFacade facade = new EventFacadeImpl(repository, access, new EventValidator(),
                mock(UserLookupFacade.class), events);
        OffsetDateTime tomorrow = OffsetDateTime.now(ZoneOffset.UTC).plusDays(2);

        facade.createEvent("organizer", 42L, new CreateEventInput("Florbal", null, "Hall", tomorrow,
                tomorrow.plusHours(2), tomorrow.minusDays(1), null));

        ArgumentCaptor<Event> saved = ArgumentCaptor.forClass(Event.class);
        ArgumentCaptor<Object> published = ArgumentCaptor.forClass(Object.class);
        InOrder order = inOrder(repository, events);
        order.verify(repository).save(saved.capture());
        order.verify(events, times(1)).publishEvent(published.capture());
        assertThat(published.getValue()).isEqualTo(
                new EventCreated(100L, 17L, saved.getValue().getDataInfo().getCreated()));
    }

    @Test
    void invalidEventIsNotPublished()
    {
        EventRepository repository = mock(EventRepository.class);
        GroupEventAccessFacade access = mock(GroupEventAccessFacade.class);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        EventFacade facade = new EventFacadeImpl(repository, access, new EventValidator(),
                mock(UserLookupFacade.class), events);
        OffsetDateTime yesterday = OffsetDateTime.now(ZoneOffset.UTC).minusDays(1);
        CreateEventInput input = new CreateEventInput("Florbal", null, "Hall", yesterday,
                yesterday.plusHours(2), yesterday.minusDays(1), null);

        assertThatThrownBy(() -> facade.createEvent("organizer", 42L, input))
                .isInstanceOf(InvalidInputException.class);
        verifyNoInteractions(repository, events);
    }
}
