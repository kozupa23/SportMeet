package cz.osu.sportmeet.discussion.application;

import cz.osu.sportmeet.discussion.application.dto.EventWriteAccess;
import cz.osu.sportmeet.discussion.application.exception.DiscussionAccessDeniedException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionEventNotFoundException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionGroupNotFoundException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionUserInactiveException;
import cz.osu.sportmeet.event.api.access.EventLookupFacade;
import cz.osu.sportmeet.event.api.access.EventSummary;
import cz.osu.sportmeet.group.api.access.GroupAccessLevel;
import cz.osu.sportmeet.group.api.access.GroupMembershipLookupFacade;
import cz.osu.sportmeet.user.api.lookup.UserLookupFacade;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests who may read and contribute to the discussion of an event and in which order the checks run.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class EventDiscussionAccessTest
{
    private static final String LOGIN = "reader";
    private static final long USER_ID = 1L;
    private static final long GROUP_ID = 2L;
    private static final long EVENT_ID = 3L;

    private final UserLookupFacade users = mock(UserLookupFacade.class);
    private final GroupMembershipLookupFacade groups = mock(GroupMembershipLookupFacade.class);
    private final EventLookupFacade events = mock(EventLookupFacade.class);
    private final EventDiscussionAccess access = new EventDiscussionAccess(users, groups, events);

    @BeforeEach
    void activeUser()
    {
        when(users.findActiveUserId(LOGIN)).thenReturn(Optional.of(USER_ID));
    }

    @Test
    void memberGetsTheEvent()
    {
        EventSummary event = new EventSummary(EVENT_ID, "Training");
        when(groups.findAccessLevel(GROUP_ID, USER_ID)).thenReturn(GroupAccessLevel.MEMBER);
        when(events.findValidEvent(GROUP_ID, EVENT_ID)).thenReturn(Optional.of(event));

        assertThat(access.requireReadAccess(LOGIN, GROUP_ID, EVENT_ID)).isEqualTo(event);
    }

    @Test
    void inactiveUserIsRejectedBeforeAnyLookup()
    {
        when(users.findActiveUserId(LOGIN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> access.requireReadAccess(LOGIN, GROUP_ID, EVENT_ID))
                .isInstanceOf(DiscussionUserInactiveException.class);
        verifyNoInteractions(groups, events);
    }

    @ParameterizedTest
    @EnumSource(value = GroupAccessLevel.class, names = "MEMBER", mode = EnumSource.Mode.EXCLUDE)
    void nonMemberNeverTriggersEventLookup(GroupAccessLevel level)
    {
        when(groups.findAccessLevel(GROUP_ID, USER_ID)).thenReturn(level);

        assertThatThrownBy(() -> access.requireReadAccess(LOGIN, GROUP_ID, EVENT_ID))
                .isExactlyInstanceOf(level == GroupAccessLevel.PUBLIC_NON_MEMBER
                        ? DiscussionAccessDeniedException.class
                        : DiscussionGroupNotFoundException.class)
                .hasMessage(level == GroupAccessLevel.PUBLIC_NON_MEMBER
                        ? "You are not allowed to read this discussion."
                        : "Group not found.");
        verifyNoInteractions(events);
    }

    @Test
    void unknownEventIsNotFound()
    {
        when(groups.findAccessLevel(GROUP_ID, USER_ID)).thenReturn(GroupAccessLevel.MEMBER);
        when(events.findValidEvent(GROUP_ID, EVENT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> access.requireReadAccess(LOGIN, GROUP_ID, EVENT_ID))
                .isInstanceOf(DiscussionEventNotFoundException.class);
    }

    @Test
    void memberMayWriteAndIsIdentified()
    {
        EventSummary event = new EventSummary(EVENT_ID, "Training");
        when(groups.findAccessLevel(GROUP_ID, USER_ID)).thenReturn(GroupAccessLevel.MEMBER);
        when(events.findValidEvent(GROUP_ID, EVENT_ID)).thenReturn(Optional.of(event));

        assertThat(access.requireWriteAccess(LOGIN, GROUP_ID, EVENT_ID))
                .isEqualTo(new EventWriteAccess(event, USER_ID));
    }

    @Test
    void inactiveUserMayNotWrite()
    {
        when(users.findActiveUserId(LOGIN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> access.requireWriteAccess(LOGIN, GROUP_ID, EVENT_ID))
                .isInstanceOf(DiscussionUserInactiveException.class);
        verifyNoInteractions(groups, events);
    }

    @ParameterizedTest
    @EnumSource(value = GroupAccessLevel.class, names = "MEMBER", mode = EnumSource.Mode.EXCLUDE)
    void nonMemberMayNotWriteAndNeverTriggersEventLookup(GroupAccessLevel level)
    {
        when(groups.findAccessLevel(GROUP_ID, USER_ID)).thenReturn(level);

        assertThatThrownBy(() -> access.requireWriteAccess(LOGIN, GROUP_ID, EVENT_ID))
                .isExactlyInstanceOf(level == GroupAccessLevel.PUBLIC_NON_MEMBER
                        ? DiscussionAccessDeniedException.class
                        : DiscussionGroupNotFoundException.class)
                .hasMessage(level == GroupAccessLevel.PUBLIC_NON_MEMBER
                        ? "You are not allowed to contribute to this discussion."
                        : "Group not found.");
        verifyNoInteractions(events);
    }

    @Test
    void writingToUnknownEventIsNotFound()
    {
        when(groups.findAccessLevel(GROUP_ID, USER_ID)).thenReturn(GroupAccessLevel.MEMBER);
        when(events.findValidEvent(GROUP_ID, EVENT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> access.requireWriteAccess(LOGIN, GROUP_ID, EVENT_ID))
                .isInstanceOf(DiscussionEventNotFoundException.class);
    }
}
