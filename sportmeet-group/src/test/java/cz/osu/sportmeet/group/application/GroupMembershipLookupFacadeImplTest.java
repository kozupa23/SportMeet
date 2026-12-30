package cz.osu.sportmeet.group.application;

import cz.osu.sportmeet.group.api.access.GroupAccessLevel;
import cz.osu.sportmeet.group.api.access.GroupMembershipLookupFacade;
import cz.osu.sportmeet.group.domain.GroupVisibility;
import cz.osu.sportmeet.group.domain.MembershipRole;
import cz.osu.sportmeet.group.persistence.entity.Group;
import cz.osu.sportmeet.group.persistence.entity.Membership;
import cz.osu.sportmeet.group.persistence.repository.GroupRepository;
import cz.osu.sportmeet.group.persistence.repository.MembershipRepository;
import cz.osu.sportmeet.user.api.lookup.UserLookupFacade;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Verifies the read-only group access lookup without Spring or database.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class GroupMembershipLookupFacadeImplTest
{
    private static final long USER_ID = 7L;
    private static final long GROUP_ID = 3L;

    private final GroupRepository groups = mock(GroupRepository.class);
    private final MembershipRepository memberships = mock(MembershipRepository.class);
    private final GroupMembershipLookupFacade facade = new GroupMembershipLookupFacadeImpl(groups,
            new GroupAccess(mock(UserLookupFacade.class), memberships));

    @ParameterizedTest
    @CsvSource({
            "OWNER, PUBLIC", "OWNER, PRIVATE",
            "SECONDARY_OWNER, PUBLIC", "SECONDARY_OWNER, PRIVATE",
            "MEMBER, PUBLIC", "MEMBER, PRIVATE"
    })
    void currentMemberOfAnyVisibilityIsMember(MembershipRole role, GroupVisibility visibility)
    {
        givenGroup(visibility);
        Membership membership = mock(Membership.class);
        when(membership.getRole()).thenReturn(role);
        when(memberships.findCurrentMembership(GROUP_ID, USER_ID)).thenReturn(Optional.of(membership));

        assertThat(facade.findAccessLevel(GROUP_ID, USER_ID)).isEqualTo(GroupAccessLevel.MEMBER);
    }

    @ParameterizedTest
    @CsvSource({"PUBLIC, PUBLIC_NON_MEMBER", "PRIVATE, PRIVATE_NON_MEMBER"})
    void nonMemberIsDistinguishedByVisibility(GroupVisibility visibility, GroupAccessLevel expected)
    {
        givenGroup(visibility);
        when(memberships.findCurrentMembership(GROUP_ID, USER_ID)).thenReturn(Optional.empty());

        assertThat(facade.findAccessLevel(GROUP_ID, USER_ID)).isEqualTo(expected);
    }

    @Test
    void missingOrInvalidGroupIsUnavailable()
    {
        when(groups.findByIdAndValidTrue(GROUP_ID)).thenReturn(Optional.empty());

        assertThat(facade.findAccessLevel(GROUP_ID, USER_ID)).isEqualTo(GroupAccessLevel.UNAVAILABLE);
        verifyNoInteractions(memberships);
    }

    @ParameterizedTest
    @EnumSource(GroupVisibility.class)
    void lookupNeverUsesTheVersionIncrementingFinder(GroupVisibility visibility)
    {
        givenGroup(visibility);
        when(memberships.findCurrentMembership(GROUP_ID, USER_ID)).thenReturn(Optional.empty());

        facade.findAccessLevel(GROUP_ID, USER_ID);

        verify(groups, never()).findForMembershipChangeByIdAndValidTrue(any());
    }

    private void givenGroup(GroupVisibility visibility)
    {
        Group group = mock(Group.class);
        when(group.getId()).thenReturn(GROUP_ID);
        when(group.getVisibility()).thenReturn(visibility);
        when(groups.findByIdAndValidTrue(GROUP_ID)).thenReturn(Optional.of(group));
    }
}
