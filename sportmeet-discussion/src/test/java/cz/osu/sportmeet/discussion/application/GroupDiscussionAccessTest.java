package cz.osu.sportmeet.discussion.application;

import cz.osu.sportmeet.discussion.application.exception.DiscussionAccessDeniedException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionGroupNotFoundException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionUserInactiveException;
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
 * Tests who may read the discussion of a group, who may contribute to it and in which order the checks run.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class GroupDiscussionAccessTest
{
    private static final String LOGIN = "writer";
    private static final long USER_ID = 1L;
    private static final long GROUP_ID = 2L;

    private final UserLookupFacade users = mock(UserLookupFacade.class);
    private final GroupMembershipLookupFacade groups = mock(GroupMembershipLookupFacade.class);
    private final GroupDiscussionAccess access = new GroupDiscussionAccess(users, groups);

    @BeforeEach
    void activeUser()
    {
        when(users.findActiveUserId(LOGIN)).thenReturn(Optional.of(USER_ID));
    }

    @Test
    void memberMayReadAndIsIdentified()
    {
        when(groups.findAccessLevel(GROUP_ID, USER_ID)).thenReturn(GroupAccessLevel.MEMBER);

        assertThat(access.requireReadAccess(LOGIN, GROUP_ID)).isEqualTo(USER_ID);
    }

    @Test
    void memberMayWriteAndIsIdentified()
    {
        when(groups.findAccessLevel(GROUP_ID, USER_ID)).thenReturn(GroupAccessLevel.MEMBER);

        assertThat(access.requireWriteAccess(LOGIN, GROUP_ID)).isEqualTo(USER_ID);
    }

    @Test
    void inactiveUserIsRejectedBeforeTheGroupIsLookedUp()
    {
        when(users.findActiveUserId(LOGIN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> access.requireReadAccess(LOGIN, GROUP_ID))
                .isInstanceOf(DiscussionUserInactiveException.class);
        assertThatThrownBy(() -> access.requireWriteAccess(LOGIN, GROUP_ID))
                .isInstanceOf(DiscussionUserInactiveException.class);
        verifyNoInteractions(groups);
    }

    @ParameterizedTest
    @EnumSource(value = GroupAccessLevel.class, names = "MEMBER", mode = EnumSource.Mode.EXCLUDE)
    void nonMemberMayNotRead(GroupAccessLevel level)
    {
        when(groups.findAccessLevel(GROUP_ID, USER_ID)).thenReturn(level);

        assertThatThrownBy(() -> access.requireReadAccess(LOGIN, GROUP_ID))
                .isExactlyInstanceOf(level == GroupAccessLevel.PUBLIC_NON_MEMBER
                        ? DiscussionAccessDeniedException.class
                        : DiscussionGroupNotFoundException.class)
                .hasMessage(level == GroupAccessLevel.PUBLIC_NON_MEMBER
                        ? "You are not allowed to read this discussion."
                        : "Group not found.");
    }

    @ParameterizedTest
    @EnumSource(value = GroupAccessLevel.class, names = "MEMBER", mode = EnumSource.Mode.EXCLUDE)
    void nonMemberMayNotWrite(GroupAccessLevel level)
    {
        when(groups.findAccessLevel(GROUP_ID, USER_ID)).thenReturn(level);

        assertThatThrownBy(() -> access.requireWriteAccess(LOGIN, GROUP_ID))
                .isExactlyInstanceOf(level == GroupAccessLevel.PUBLIC_NON_MEMBER
                        ? DiscussionAccessDeniedException.class
                        : DiscussionGroupNotFoundException.class)
                .hasMessage(level == GroupAccessLevel.PUBLIC_NON_MEMBER
                        ? "You are not allowed to contribute to this discussion."
                        : "Group not found.");
    }
}
