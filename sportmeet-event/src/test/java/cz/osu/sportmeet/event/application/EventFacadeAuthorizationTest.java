package cz.osu.sportmeet.event.application;

import cz.osu.sportmeet.event.application.dto.CreateEventInput;
import cz.osu.sportmeet.event.application.validation.EventValidator;
import cz.osu.sportmeet.event.persistence.repository.EventRepository;
import cz.osu.sportmeet.group.api.access.EventGroupAccessDeniedException;
import cz.osu.sportmeet.group.api.access.GroupEventAccessFacade;
import cz.osu.sportmeet.user.api.lookup.UserLookupFacade;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Ensures unauthorized creation attempts to do not write event data.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
class EventFacadeAuthorizationTest
{
    @Test
    void rejectsUnauthorizedUserBeforePersistence()
    {
        EventRepository repository = mock(EventRepository.class);
        GroupEventAccessFacade access = mock(GroupEventAccessFacade.class);
        when(access.requireEventCreationPermission("member", 42L))
                .thenThrow(new EventGroupAccessDeniedException());
        OffsetDateTime start = OffsetDateTime.now(ZoneOffset.UTC).plusDays(2);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        EventFacade facade = new EventFacadeImpl(repository, access, new EventValidator(),
                mock(UserLookupFacade.class), events);
        CreateEventInput input = new CreateEventInput("Florbal", null, "Hall", start,
                start.plusHours(1), start.minusDays(1), null);

        assertThatThrownBy(() -> facade.createEvent("member", 42L, input))
                .isInstanceOf(EventGroupAccessDeniedException.class);
        verifyNoInteractions(repository);
        verifyNoInteractions(events);
    }
}
