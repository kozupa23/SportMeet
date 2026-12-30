package cz.osu.sportmeet.event.application;

import cz.osu.sportmeet.event.application.exception.EventNotFoundException;
import cz.osu.sportmeet.event.application.validation.EventValidator;
import cz.osu.sportmeet.event.persistence.repository.EventRepository;
import cz.osu.sportmeet.group.api.access.EventGroupAccessDeniedException;
import cz.osu.sportmeet.group.api.access.GroupEventAccessFacade;
import cz.osu.sportmeet.user.api.lookup.UserLookupFacade;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Verifies detail authorization and scoped lookup ordering.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
class EventDetailTest
{
    @Test
    void rejectsBeforeReadingEventOrAuthor()
    {
        EventRepository repository = mock(EventRepository.class);
        GroupEventAccessFacade access = mock(GroupEventAccessFacade.class);
        UserLookupFacade users = mock(UserLookupFacade.class);
        doThrow(new EventGroupAccessDeniedException()).when(access).requireEventReadPermission("reader", 42L);
        EventFacade facade = new EventFacadeImpl(repository, access, new EventValidator(), users,
                mock(ApplicationEventPublisher.class));

        assertThatThrownBy(() -> facade.getEventDetail("reader", 42L, 105L)).isInstanceOf(EventGroupAccessDeniedException.class);
        verifyNoInteractions(repository, users);
    }

    @Test
    void missingScopedEventDoesNotReadAuthor()
    {
        EventRepository repository = mock(EventRepository.class);
        GroupEventAccessFacade access = mock(GroupEventAccessFacade.class);
        UserLookupFacade users = mock(UserLookupFacade.class);
        when(repository.findByIdAndGroupIdAndValidTrue(105L, 42L)).thenReturn(Optional.empty());
        EventFacade facade = new EventFacadeImpl(repository, access, new EventValidator(), users,
                mock(ApplicationEventPublisher.class));

        assertThatThrownBy(() -> facade.getEventDetail("reader", 42L, 105L)).isInstanceOf(EventNotFoundException.class);
        var order = inOrder(access, repository);
        order.verify(access).requireEventReadPermission("reader", 42L);
        order.verify(repository).findByIdAndGroupIdAndValidTrue(105L, 42L);
        verifyNoMoreInteractions(repository);
        verifyNoInteractions(users);
    }
}
