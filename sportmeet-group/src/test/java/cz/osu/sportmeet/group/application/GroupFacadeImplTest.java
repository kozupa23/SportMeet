package cz.osu.sportmeet.group.application;

import cz.osu.sportmeet.common.application.InvalidInputException;
import cz.osu.sportmeet.common.application.PageResult;
import cz.osu.sportmeet.common.persistence.DataInfoObjectType;
import cz.osu.sportmeet.group.api.lifecycle.GroupCreated;
import cz.osu.sportmeet.group.application.dto.AddMemberInput;
import cz.osu.sportmeet.group.application.dto.CreateGroupInput;
import cz.osu.sportmeet.group.application.dto.CreatedGroup;
import cz.osu.sportmeet.group.application.dto.GroupDetail;
import cz.osu.sportmeet.group.application.dto.GroupMember;
import cz.osu.sportmeet.group.application.dto.MyGroup;
import cz.osu.sportmeet.group.application.dto.UpdateGroupInput;
import cz.osu.sportmeet.group.application.exception.AlreadyMemberException;
import cz.osu.sportmeet.group.application.exception.ConcurrentGroupModificationException;
import cz.osu.sportmeet.group.application.exception.GroupAccessDeniedException;
import cz.osu.sportmeet.group.application.exception.GroupNotFoundException;
import cz.osu.sportmeet.group.application.exception.InactiveUserException;
import cz.osu.sportmeet.group.application.exception.MemberNotFoundException;
import cz.osu.sportmeet.group.application.exception.MemberNotRemovableException;
import cz.osu.sportmeet.group.application.exception.MembershipAlreadyEndedException;
import cz.osu.sportmeet.group.application.exception.UnknownUserException;
import cz.osu.sportmeet.group.application.validation.GroupValidator;
import cz.osu.sportmeet.group.domain.GroupHistoryAttribute;
import cz.osu.sportmeet.group.domain.GroupVisibility;
import cz.osu.sportmeet.group.domain.MembershipRole;
import cz.osu.sportmeet.group.domain.MembershipStatus;
import cz.osu.sportmeet.group.domain.event.GroupAttributeChanged;
import cz.osu.sportmeet.group.persistence.entity.Group;
import cz.osu.sportmeet.group.persistence.entity.Membership;
import cz.osu.sportmeet.group.persistence.repository.GroupRepository;
import cz.osu.sportmeet.group.persistence.repository.MembershipRepository;
import cz.osu.sportmeet.user.api.lookup.UserLookupFacade;
import cz.osu.sportmeet.user.api.lookup.UserSummary;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Verifies the group use cases without Spring, web or database.
 * Atomicity of founding is covered by {@code GroupCreationTransactionTest}.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class GroupFacadeImplTest
{
    private static final long USER_ID = 7L;
    private static final long GROUP_ID = 3L;
    private static final long TARGET_ID = 9L;
    private static final OffsetDateTime CREATED_AT = OffsetDateTime.parse("2026-11-20T18:00:00Z");

    private final GroupRepository groups = mock(GroupRepository.class);
    private final MembershipRepository memberships = mock(MembershipRepository.class);
    private final UserLookupFacade userLookup = mock(UserLookupFacade.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final GroupFacadeImpl facade = new GroupFacadeImpl(groups, memberships, new GroupValidator(),
            new GroupAccess(userLookup, memberships), userLookup, events);

    @BeforeEach
    void setUp()
    {
        when(userLookup.findActiveUserId("runner")).thenReturn(Optional.of(USER_ID));
        // Simulates the database assigning the IDENTITY key on insert.
        when(groups.save(any(Group.class))).thenAnswer(invocation ->
        {
            Group group = invocation.getArgument(0);
            ReflectionTestUtils.setField(group, "id", GROUP_ID);

            return group;
        });
        when(memberships.save(any(Membership.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    /**
     * Only a founded group is announced. A test that founds one verifies it itself, so here nothing may be left:
     * neither for a refused founding, nor for any other use case.
     */
    @AfterEach
    void nothingElseIsAnnounced()
    {
        verifyNoMoreInteractions(events);
    }

    // ---------------------------------------------------------------- founding a group (US-04-01)

    @Test
    void foundsNormalizedGroupWithFounderAsItsOnlyOwner()
    {
        CreatedGroup created = facade.createGroup("runner",
                new CreateGroupInput("  Florbal Ostrava ", "  Weekly training ", GroupVisibility.PUBLIC));

        assertThat(created).isEqualTo(new CreatedGroup(GROUP_ID, "Florbal Ostrava", "Weekly training",
                GroupVisibility.PUBLIC));

        ArgumentCaptor<Group> group = ArgumentCaptor.forClass(Group.class);
        ArgumentCaptor<Membership> membership = ArgumentCaptor.forClass(Membership.class);
        InOrder order = inOrder(groups, memberships, events);
        order.verify(groups).save(group.capture());
        order.verify(memberships).save(membership.capture());
        // Announced last, so that a listener finds the whole group including its owner.
        order.verify(events).publishEvent(new GroupCreated(GROUP_ID, USER_ID,
                group.getValue().getDataInfo().getCreated()));

        assertThat(group.getValue().isValid()).isTrue();
        assertThat(group.getValue().getDataInfo().getCreatedByObjectType()).isEqualTo(DataInfoObjectType.USER);
        assertThat(group.getValue().getDataInfo().getCreatedByObjectId()).contains(USER_ID);

        assertThat(membership.getValue().getGroupId()).isEqualTo(GROUP_ID);
        assertThat(membership.getValue().getUserId()).isEqualTo(USER_ID);
        assertThat(membership.getValue().getRole()).isEqualTo(MembershipRole.OWNER);
        assertThat(membership.getValue().getStatus()).isEqualTo(MembershipStatus.ACTIVE);
        assertThat(membership.getValue().getDataInfo().getCreated())
                .isEqualTo(group.getValue().getDataInfo().getCreated());
    }

    @Test
    void usesPrivateVisibilityWhenNoneRequested()
    {
        CreatedGroup created = facade.createGroup("runner", new CreateGroupInput("Volejbal", null, null));

        assertThat(created.visibility()).isEqualTo(GroupVisibility.PRIVATE);
        assertThat(created.description()).isNull();
        verify(events).publishEvent(any(GroupCreated.class));
    }

    @Test
    void inactiveUserCannotFoundGroup()
    {
        when(userLookup.findActiveUserId("blocked")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.createGroup("blocked", new CreateGroupInput("Volejbal", null, null)))
                .isInstanceOf(InactiveUserException.class);
        verifyNoInteractions(groups, memberships);
    }

    /**
     * The facade checks the account before its own business validation.
     * (Bean Validation of the HTTP request runs even earlier, in the controller.)
     */
    @Test
    void inactiveUserIsRejectedBeforeBusinessValidation()
    {
        when(userLookup.findActiveUserId("blocked")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.createGroup("blocked", new CreateGroupInput("   ", null, null)))
                .isInstanceOf(InactiveUserException.class);
    }

    @Test
    void invalidDataCreatesNothing()
    {
        assertThatThrownBy(() -> facade.createGroup("runner", new CreateGroupInput("   ", null, null)))
                .isInstanceOf(InvalidInputException.class);
        assertThatThrownBy(() -> facade.createGroup("runner",
                new CreateGroupInput("Volejbal", "x".repeat(GroupValidator.DESCRIPTION_MAX_LENGTH + 1), null)))
                .isInstanceOf(InvalidInputException.class);

        verify(userLookup, times(2)).findActiveUserId("runner");
        verifyNoInteractions(groups, memberships);
    }

    // ---------------------------------------------------------------- group detail (US-04-02)

    /**
     * AC3–AC6: current members are listed with their roles, owner first, names in Czech order
     * (in Czech, "Ch" sorts after "H").
     */
    @Test
    void memberSeesGroupWithCurrentMembersOrderedByRoleAndName()
    {
        validGroup(GroupVisibility.PRIVATE);
        when(memberships.findCurrentMembership(GROUP_ID, USER_ID))
                .thenReturn(Optional.of(membership(USER_ID, MembershipRole.MEMBER)));
        when(memberships.findCurrentMembers(GROUP_ID)).thenReturn(List.of(
                membership(USER_ID, MembershipRole.MEMBER),
                membership(20L, MembershipRole.MEMBER),
                membership(30L, MembershipRole.OWNER),
                membership(40L, MembershipRole.SECONDARY_OWNER),
                membership(50L, MembershipRole.MEMBER)));
        when(userLookup.findUserSummaries(anyCollection())).thenReturn(List.of(
                new UserSummary(USER_ID, "Ivan"),
                new UserSummary(20L, "Chrudoš"),
                new UserSummary(30L, "Zdeněk"),
                new UserSummary(40L, "Anna"),
                new UserSummary(50L, "Hana")));

        GroupDetail detail = facade.getGroup("runner", GROUP_ID);

        assertThat(detail.name()).isEqualTo("Florbal Ostrava");
        assertThat(detail.description()).isEqualTo("Weekly training");
        assertThat(detail.myRole()).isEqualTo(MembershipRole.MEMBER);
        assertThat(detail.members()).extracting(GroupMember::displayName)
                .containsExactly("Zdeněk", "Anna", "Hana", "Chrudoš", "Ivan");
        assertThat(detail.members()).extracting(GroupMember::role).containsExactly(
                MembershipRole.OWNER, MembershipRole.SECONDARY_OWNER,
                MembershipRole.MEMBER, MembershipRole.MEMBER, MembershipRole.MEMBER);

        // All members' names come from a single lookup, not one lookup per member.
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<Long>> ids = ArgumentCaptor.forClass(Collection.class);
        verify(userLookup, times(1)).findUserSummaries(ids.capture());
        assertThat(ids.getValue()).containsExactlyInAnyOrder(USER_ID, 20L, 30L, 40L, 50L);
    }

    /**
     * AC3, AC8: membership, not visibility, decides whether members are shown; a member of a public group
     * sees them too.
     */
    @Test
    void memberOfPublicGroupAlsoSeesMembers()
    {
        validGroup(GroupVisibility.PUBLIC);
        when(memberships.findCurrentMembership(GROUP_ID, USER_ID))
                .thenReturn(Optional.of(membership(USER_ID, MembershipRole.MEMBER)));
        when(memberships.findCurrentMembers(GROUP_ID)).thenReturn(List.of(
                membership(USER_ID, MembershipRole.MEMBER), membership(30L, MembershipRole.OWNER)));
        when(userLookup.findUserSummaries(anyCollection())).thenReturn(List.of(
                new UserSummary(USER_ID, "Ivan"), new UserSummary(30L, "Zdeněk")));

        GroupDetail detail = facade.getGroup("runner", GROUP_ID);

        assertThat(detail.myRole()).isEqualTo(MembershipRole.MEMBER);
        assertThat(detail.members()).extracting(GroupMember::displayName).containsExactly("Zdeněk", "Ivan");
    }

    /**
     * AC1, AC2, AC8: a non-member sees only basic information of a public group, never its members.
     */
    @Test
    void nonMemberSeesOnlyBasicInformationOfPublicGroup()
    {
        validGroup(GroupVisibility.PUBLIC);
        when(memberships.findCurrentMembership(GROUP_ID, USER_ID)).thenReturn(Optional.empty());

        GroupDetail detail = facade.getGroup("runner", GROUP_ID);

        assertThat(detail.visibility()).isEqualTo(GroupVisibility.PUBLIC);
        assertThat(detail.myRole()).isNull();
        assertThat(detail.members()).isNull();
        verify(memberships, never()).findCurrentMembers(any());
        verify(userLookup, never()).findUserSummaries(anyCollection());
    }

    /**
     * AC8, AC10: a private group looks exactly like a missing one to a non-member.
     */
    @Test
    void nonMemberOfPrivateGroupGetsSameResultAsForMissingGroup()
    {
        validGroup(GroupVisibility.PRIVATE);
        when(memberships.findCurrentMembership(GROUP_ID, USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.getGroup("runner", GROUP_ID)).isInstanceOf(GroupNotFoundException.class);
        verify(memberships, never()).findCurrentMembers(any());
    }

    /**
     * AC9, AC10: missing and invalidated groups (the repository returns only valid ones) are not found,
     * not even for their members.
     */
    @Test
    void missingOrInvalidatedGroupIsNotFound()
    {
        when(groups.findByIdAndValidTrue(GROUP_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.getGroup("runner", GROUP_ID)).isInstanceOf(GroupNotFoundException.class);
        verifyNoInteractions(memberships);
    }

    @Test
    void inactiveUserCannotViewGroup()
    {
        when(userLookup.findActiveUserId("blocked")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.getGroup("blocked", GROUP_ID)).isInstanceOf(InactiveUserException.class);
        verifyNoInteractions(groups, memberships);
    }

    // ---------------------------------------------------------------- changing a group (US-04-03)

    /**
     * AC1, AC2, AC5, AC7: the owner changes all attributes; the group is saved with one event per change
     * (the events become history entries) and the updated detail is returned.
     */
    @Test
    void ownerChangesAttributesAndChangesAreRecorded()
    {
        Group group = validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);

        GroupDetail detail = facade.updateGroup("runner", GROUP_ID,
                new UpdateGroupInput("  Florbal Poruba ", "", GroupVisibility.PUBLIC, 0L));

        assertThat(detail.name()).isEqualTo("Florbal Poruba");
        assertThat(detail.description()).isNull();
        assertThat(detail.visibility()).isEqualTo(GroupVisibility.PUBLIC);
        assertThat(detail.myRole()).isEqualTo(MembershipRole.OWNER);
        verify(groups).saveAndFlush(group);
        assertThat(group.getDomainEvents())
                .extracting(GroupAttributeChanged::attribute, GroupAttributeChanged::oldValue,
                        GroupAttributeChanged::newValue, GroupAttributeChanged::changedBy)
                .containsExactly(
                        tuple(GroupHistoryAttribute.NAME, "Florbal Ostrava", "Florbal Poruba", USER_ID),
                        tuple(GroupHistoryAttribute.DESCRIPTION, "Weekly training", null, USER_ID),
                        tuple(GroupHistoryAttribute.VISIBILITY, "PRIVATE", "PUBLIC", USER_ID));
        assertThat(group.getDataInfo().getModifiedByObjectId()).contains(USER_ID);
    }

    @Test
    void omittedAttributesStayAndSameValuesSaveNothing()
    {
        Group group = validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);

        GroupDetail detail = facade.updateGroup("runner", GROUP_ID,
                new UpdateGroupInput("Florbal Ostrava", null, null, 0L));

        assertThat(detail.description()).isEqualTo("Weekly training");
        assertThat(group.getDomainEvents()).isEmpty();
        verify(groups, never()).saveAndFlush(any());
    }

    /**
     * AC4: only the primary owner may change the group (decision for UC-04 open question Q2).
     */
    @Test
    void onlyOwnerMayChangeGroup()
    {
        for (MembershipRole role : new MembershipRole[]{MembershipRole.SECONDARY_OWNER, MembershipRole.MEMBER})
        {
            Group group = validGroup(GroupVisibility.PRIVATE);
            actingUserHasRole(role);

            assertThatThrownBy(() -> facade.updateGroup("runner", GROUP_ID,
                    new UpdateGroupInput("Renamed", null, null, 0L)))
                    .as("role %s", role)
                    .isInstanceOf(GroupAccessDeniedException.class);
            assertThat(group.getName()).isEqualTo("Florbal Ostrava");
        }
        verify(groups, never()).saveAndFlush(any());
    }

    /**
     * A non-member who can see a public group is told they lack permission; a private group stays hidden.
     */
    @Test
    void nonMemberIsDeniedOrDoesNotSeeTheGroup()
    {
        validGroup(GroupVisibility.PUBLIC);
        when(memberships.findCurrentMembership(GROUP_ID, USER_ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> facade.updateGroup("runner", GROUP_ID,
                new UpdateGroupInput("Renamed", null, null, 0L))).isInstanceOf(GroupAccessDeniedException.class);

        validGroup(GroupVisibility.PRIVATE);
        assertThatThrownBy(() -> facade.updateGroup("runner", GROUP_ID,
                new UpdateGroupInput("Renamed", null, null, 0L))).isInstanceOf(GroupNotFoundException.class);

        verify(groups, never()).saveAndFlush(any());
    }

    /**
     * AC8, AC9: a change based on an outdated version must not overwrite newer data.
     */
    @Test
    void changeBasedOnOutdatedVersionIsRejectedWithoutChanges()
    {
        Group group = validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);

        assertThatThrownBy(() -> facade.updateGroup("runner", GROUP_ID,
                new UpdateGroupInput("Renamed", null, null, 5L)))
                .isInstanceOf(ConcurrentGroupModificationException.class);

        assertThat(group.getName()).isEqualTo("Florbal Ostrava");
        assertThat(group.getDomainEvents()).isEmpty();
        verify(groups, never()).saveAndFlush(any());
    }

    /**
     * AC8, AC9: a concurrent change of the same row detected by the database is also reported as a conflict.
     */
    @Test
    void concurrentChangeDetectedOnFlushIsReportedAsConflict()
    {
        validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);
        when(groups.saveAndFlush(any(Group.class)))
                .thenThrow(new ObjectOptimisticLockingFailureException(Group.class, GROUP_ID));

        assertThatThrownBy(() -> facade.updateGroup("runner", GROUP_ID,
                new UpdateGroupInput("Renamed", null, null, 0L)))
                .isInstanceOf(ConcurrentGroupModificationException.class);
    }

    /**
     * AC3: an empty request and invalid values are rejected before anything changes.
     */
    @Test
    void emptyOrInvalidChangeIsRejected()
    {
        Group group = validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);

        assertThatThrownBy(() -> facade.updateGroup("runner", GROUP_ID,
                new UpdateGroupInput(null, null, null, 0L))).isInstanceOf(InvalidInputException.class);
        assertThatThrownBy(() -> facade.updateGroup("runner", GROUP_ID,
                new UpdateGroupInput("   ", null, null, 0L))).isInstanceOf(InvalidInputException.class);
        assertThatThrownBy(() -> facade.updateGroup("runner", GROUP_ID,
                new UpdateGroupInput(null, "Null\u0000Byte", null, 0L))).isInstanceOf(InvalidInputException.class);

        assertThat(group.getDomainEvents()).isEmpty();
        verify(groups, never()).saveAndFlush(any());
    }

    @Test
    void inactiveUserCannotChangeGroup()
    {
        when(userLookup.findActiveUserId("blocked")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.updateGroup("blocked", GROUP_ID,
                new UpdateGroupInput("Renamed", null, null, 0L))).isInstanceOf(InactiveUserException.class);
        verifyNoInteractions(groups, memberships);
    }

    // ---------------------------------------------------------------- adding a member (US-04-04)

    @Test
    void ownerAddsActiveUserAsMember()
    {
        Group group = validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);
        when(userLookup.findActiveUserId("target")).thenReturn(Optional.of(9L));

        GroupDetail detail = facade.addMember("runner", GROUP_ID, new AddMemberInput("target"));

        ArgumentCaptor<Membership> saved = ArgumentCaptor.forClass(Membership.class);
        verify(memberships).save(saved.capture());
        Membership added = saved.getValue();
        assertThat(added.getGroupId()).isEqualTo(GROUP_ID);
        assertThat(added.getUserId()).isEqualTo(9L);
        assertThat(added.getRole()).isEqualTo(MembershipRole.MEMBER);
        assertThat(added.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
        assertThat(added.getDataInfo().getCreatedByObjectId()).contains(USER_ID);
        assertThat(added.getDataInfo().getCreatedByObjectType()).isEqualTo(DataInfoObjectType.USER);
        assertThat(detail.myRole()).isEqualTo(MembershipRole.OWNER);
        // The forced version increment happens at commit, so the response already carries the next version.
        assertThat(detail.version()).isEqualTo(group.getVersion() + 1);
    }

    @Test
    void concurrentInsertCaughtByDatabaseIsConflict()
    {
        validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);
        when(userLookup.findActiveUserId("target")).thenReturn(Optional.of(9L));
        when(memberships.save(any(Membership.class))).thenThrow(
                new DataIntegrityViolationException("duplicate",
                        new RuntimeException("hibernate", new SQLException("duplicate key", "23505"))));

        assertThatThrownBy(() -> facade.addMember("runner", GROUP_ID, new AddMemberInput("target")))
                .isInstanceOf(ConcurrentGroupModificationException.class);
    }

    @Test
    void otherIntegrityFailureIsNotReportedAsConflict()
    {
        validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);
        when(userLookup.findActiveUserId("target")).thenReturn(Optional.of(9L));
        DataIntegrityViolationException failure = new DataIntegrityViolationException("history failed");
        when(memberships.save(any(Membership.class))).thenThrow(failure);

        assertThatThrownBy(() -> facade.addMember("runner", GROUP_ID, new AddMemberInput("target")))
                .isSameAs(failure);
    }

    @Test
    void secondaryOwnerMayAddMember()
    {
        validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.SECONDARY_OWNER);
        when(userLookup.findActiveUserId("target")).thenReturn(Optional.of(9L));

        facade.addMember("runner", GROUP_ID, new AddMemberInput("target"));

        ArgumentCaptor<Membership> saved = ArgumentCaptor.forClass(Membership.class);
        verify(memberships).save(saved.capture());
        assertThat(saved.getValue().getRole()).isEqualTo(MembershipRole.MEMBER);
    }

    @Test
    void memberMayNotAddAndLoginIsNotLookedUp()
    {
        validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.MEMBER);

        assertThatThrownBy(() -> facade.addMember("runner", GROUP_ID, new AddMemberInput("target")))
                .isInstanceOf(GroupAccessDeniedException.class);
        verify(userLookup, never()).findActiveUserId("target");
        verify(memberships, never()).save(any());
    }

    @Test
    void nonMemberOfPublicGroupIsDeniedAndOfPrivateGroupDoesNotSeeIt()
    {
        validGroup(GroupVisibility.PUBLIC);
        assertThatThrownBy(() -> facade.addMember("runner", GROUP_ID, new AddMemberInput("target")))
                .isInstanceOf(GroupAccessDeniedException.class);

        validGroup(GroupVisibility.PRIVATE);
        assertThatThrownBy(() -> facade.addMember("runner", GROUP_ID, new AddMemberInput("target")))
                .isInstanceOf(GroupNotFoundException.class);

        verify(userLookup, never()).findActiveUserId("target");
        verify(memberships, never()).save(any());
    }

    @Test
    void missingOrInvalidGroupIsNotFound()
    {
        when(groups.findForMembershipChangeByIdAndValidTrue(GROUP_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.addMember("runner", GROUP_ID, new AddMemberInput("target")))
                .isInstanceOf(GroupNotFoundException.class);
        verify(memberships, never()).save(any());
    }

    @Test
    void addingMemberUsesOptimisticGroupLoad()
    {
        validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);
        when(userLookup.findActiveUserId("target")).thenReturn(Optional.of(9L));

        facade.addMember("runner", GROUP_ID, new AddMemberInput("target"));

        verify(groups).findForMembershipChangeByIdAndValidTrue(GROUP_ID);
        verify(groups, never()).findByIdAndValidTrue(any());
    }

    @Test
    void inactiveUserCannotAddMember()
    {
        when(userLookup.findActiveUserId("blocked")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.addMember("blocked", GROUP_ID, new AddMemberInput("target")))
                .isInstanceOf(InactiveUserException.class);
        verifyNoInteractions(groups, memberships);
    }

    @Test
    void unknownOrInactiveLoginIsRejected()
    {
        validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);
        when(userLookup.findActiveUserId("ghost")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.addMember("runner", GROUP_ID, new AddMemberInput("ghost")))
                .isInstanceOf(UnknownUserException.class);
        verify(memberships, never()).save(any());
    }

    @Test
    void loginWithControlCharacterIsUnknownWithoutLookup()
    {
        validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);

        assertThatThrownBy(() -> facade.addMember("runner", GROUP_ID, new AddMemberInput("a\u0000b")))
                .isInstanceOf(UnknownUserException.class);
        verify(userLookup, never()).findActiveUserId("a\u0000b");
        verify(memberships, never()).save(any());
    }

    @Test
    void loginWithSurroundingWhitespaceIsPassedToUserModuleForNormalization()
    {
        validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);
        when(userLookup.findActiveUserId("target\n")).thenReturn(Optional.of(9L));

        assertThatCode(() -> facade.addMember("runner", GROUP_ID, new AddMemberInput("target\n")))
                .doesNotThrowAnyException();
        verify(memberships).save(any());
    }

    @Test
    void activeMemberCannotBeAddedAgain()
    {
        validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);
        when(userLookup.findActiveUserId("target")).thenReturn(Optional.of(9L));
        when(memberships.findCurrentMembership(GROUP_ID, 9L))
                .thenReturn(Optional.of(membership(9L, MembershipRole.MEMBER)));

        assertThatThrownBy(() -> facade.addMember("runner", GROUP_ID, new AddMemberInput("target")))
                .isInstanceOf(AlreadyMemberException.class);
        // The owner adding themselves is rejected the same way.
        assertThatThrownBy(() -> facade.addMember("runner", GROUP_ID, new AddMemberInput("runner")))
                .isInstanceOf(AlreadyMemberException.class);
        verify(memberships, never()).save(any());
    }

    // ---------------------------------------------------------------- removing a member (US-04-05)

    @Test
    void ownerRemovesMemberAndMembershipEnds()
    {
        Group group = validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);
        targetHasCurrentRole(MembershipRole.MEMBER);

        GroupDetail detail = facade.removeMember("runner", GROUP_ID, TARGET_ID);

        ArgumentCaptor<Membership> saved = ArgumentCaptor.forClass(Membership.class);
        verify(memberships).save(saved.capture());
        Membership removed = saved.getValue();
        assertThat(removed.getUserId()).isEqualTo(TARGET_ID);
        assertThat(removed.getStatus()).isEqualTo(MembershipStatus.ENDED);
        assertThat(removed.getEndedAt()).isNotNull();
        assertThat(removed.getDataInfo().getModifiedByObjectId()).contains(USER_ID);
        assertThat(removed.getDataInfo().getModifiedByObjectType()).contains(DataInfoObjectType.USER);
        assertThat(detail.myRole()).isEqualTo(MembershipRole.OWNER);
        // The forced version increment happens at commit, so the response already carries the next version.
        assertThat(detail.version()).isEqualTo(group.getVersion() + 1);
    }

    @Test
    void ownerCannotRemoveSecondaryOwner()
    {
        validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);
        targetHasCurrentRole(MembershipRole.SECONDARY_OWNER);

        assertThatThrownBy(() -> facade.removeMember("runner", GROUP_ID, TARGET_ID))
                .isInstanceOf(MemberNotRemovableException.class)
                .hasMessage("Members with this role cannot be removed.");
        verify(memberships, never()).save(any());
    }

    @Test
    void ownerCannotRemoveThemselves()
    {
        validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);

        assertThatThrownBy(() -> facade.removeMember("runner", GROUP_ID, USER_ID))
                .isInstanceOf(MemberNotRemovableException.class)
                .hasMessage("The group owner cannot be removed.");
        verify(memberships, never()).save(any());
    }

    @Test
    void secondaryOwnerAndMemberMayNotRemove()
    {
        for (MembershipRole role : List.of(MembershipRole.SECONDARY_OWNER, MembershipRole.MEMBER))
        {
            validGroup(GroupVisibility.PRIVATE);
            actingUserHasRole(role);
            targetHasCurrentRole(MembershipRole.MEMBER);

            assertThatThrownBy(() -> facade.removeMember("runner", GROUP_ID, TARGET_ID))
                    .isInstanceOf(GroupAccessDeniedException.class);
        }

        // The actor's own membership is resolved through the same mock, so only the target's lookups count.
        verify(memberships, never()).findCurrentMembership(GROUP_ID, TARGET_ID);
        verify(memberships, never()).hasEndedMembership(GROUP_ID, TARGET_ID);
        verify(memberships, never()).save(any());
    }

    @Test
    void removalByNonMemberOfPublicGroupIsDeniedAndOfPrivateGroupDoesNotSeeIt()
    {
        validGroup(GroupVisibility.PUBLIC);
        assertThatThrownBy(() -> facade.removeMember("runner", GROUP_ID, TARGET_ID))
                .isInstanceOf(GroupAccessDeniedException.class);

        validGroup(GroupVisibility.PRIVATE);
        assertThatThrownBy(() -> facade.removeMember("runner", GROUP_ID, TARGET_ID))
                .isInstanceOf(GroupNotFoundException.class);

        verify(memberships, never()).findCurrentMembership(GROUP_ID, TARGET_ID);
        verify(memberships, never()).save(any());
    }

    @Test
    void removalFromMissingOrInvalidGroupIsNotFound()
    {
        when(groups.findForMembershipChangeByIdAndValidTrue(GROUP_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.removeMember("runner", GROUP_ID, TARGET_ID))
                .isInstanceOf(GroupNotFoundException.class);
        verify(memberships, never()).save(any());
    }

    @Test
    void alreadyEndedMembershipIsRejected()
    {
        validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);
        when(memberships.hasEndedMembership(GROUP_ID, TARGET_ID)).thenReturn(true);

        assertThatThrownBy(() -> facade.removeMember("runner", GROUP_ID, TARGET_ID))
                .isInstanceOf(MembershipAlreadyEndedException.class)
                .hasMessage("The membership has already ended.");
        verify(memberships, never()).save(any());
    }

    @Test
    void userWithoutMembershipIsNotFound()
    {
        validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);

        assertThatThrownBy(() -> facade.removeMember("runner", GROUP_ID, TARGET_ID))
                .isInstanceOf(MemberNotFoundException.class)
                .hasMessage("The user is not a member of the group.");
        verify(memberships, never()).save(any());
    }

    @Test
    void removingMemberUsesOptimisticGroupLoad()
    {
        validGroup(GroupVisibility.PRIVATE);
        actingUserHasRole(MembershipRole.OWNER);
        targetHasCurrentRole(MembershipRole.MEMBER);

        facade.removeMember("runner", GROUP_ID, TARGET_ID);

        verify(groups).findForMembershipChangeByIdAndValidTrue(GROUP_ID);
        verify(groups, never()).findByIdAndValidTrue(any());
    }

    @Test
    void inactiveUserCannotRemoveMember()
    {
        when(userLookup.findActiveUserId("blocked")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.removeMember("blocked", GROUP_ID, TARGET_ID))
                .isInstanceOf(InactiveUserException.class);
        verifyNoInteractions(groups, memberships);
    }

    // ---------------------------------------------------------------- my groups (US-04-02 AC11)

    @Test
    void listsGroupsWithMyRoleFromMemberships()
    {
        when(memberships.findCurrentMembershipsOfUser(USER_ID)).thenReturn(List.of(
                membership(3L, USER_ID, MembershipRole.OWNER),
                membership(4L, USER_ID, MembershipRole.SECONDARY_OWNER)));
        Group first = persistedGroup(3L, "Atletika", GroupVisibility.PUBLIC);
        Group second = persistedGroup(4L, "Florbal", GroupVisibility.PRIVATE);
        when(groups.findByIdInAndValidTrue(any(), any())).thenReturn(
                new PageImpl<>(List.of(first, second), PageRequest.of(1, 2), 5));

        PageResult<MyGroup> result = facade.listMyGroups("runner", 1, 2);

        assertThat(result.content()).containsExactly(
                new MyGroup(3L, "Atletika", GroupVisibility.PUBLIC, MembershipRole.OWNER),
                new MyGroup(4L, "Florbal", GroupVisibility.PRIVATE, MembershipRole.SECONDARY_OWNER));
        assertThat(result.page()).isEqualTo(1);
        assertThat(result.size()).isEqualTo(2);
        assertThat(result.totalElements()).isEqualTo(5);
        assertThat(result.totalPages()).isEqualTo(3);
    }

    @Test
    void queriesValidGroupsOfMyMembershipsSortedByNameAndId()
    {
        when(memberships.findCurrentMembershipsOfUser(USER_ID)).thenReturn(List.of(
                membership(3L, USER_ID, MembershipRole.OWNER),
                membership(4L, USER_ID, MembershipRole.MEMBER)));
        when(groups.findByIdInAndValidTrue(any(), any()))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(1, 5), 0));

        facade.listMyGroups("runner", 1, 5);

        ArgumentCaptor<Collection<Long>> ids = ArgumentCaptor.captor();
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(groups).findByIdInAndValidTrue(ids.capture(), pageable.capture());
        assertThat(ids.getValue()).containsExactlyInAnyOrder(3L, 4L);
        assertThat(pageable.getValue())
                .isEqualTo(PageRequest.of(1, 5, Sort.by(Sort.Order.asc("name"), Sort.Order.asc("id"))));
    }

    @Test
    void noMembershipsMeansEmptyPageWithoutGroupQuery()
    {
        when(memberships.findCurrentMembershipsOfUser(USER_ID)).thenReturn(List.of());

        PageResult<MyGroup> result = facade.listMyGroups("runner", 0, 20);

        assertThat(result.content()).isEmpty();
        assertThat(result.totalElements()).isZero();
        verify(groups, never()).findByIdInAndValidTrue(any(), any());
    }

    @Test
    void rejectsInvalidPaging()
    {
        assertThatThrownBy(() -> facade.listMyGroups("runner", -1, 20))
                .isInstanceOf(InvalidInputException.class)
                .hasMessage("Page must not be negative.");
        assertThatThrownBy(() -> facade.listMyGroups("runner", 0, 0))
                .isInstanceOf(InvalidInputException.class)
                .hasMessage("Page size must be between 1 and 100.");
        assertThatThrownBy(() -> facade.listMyGroups("runner", 0, 101))
                .isInstanceOf(InvalidInputException.class)
                .hasMessage("Page size must be between 1 and 100.");
        assertThatThrownBy(() -> facade.listMyGroups("runner", Integer.MAX_VALUE, 100))
                .isInstanceOf(InvalidInputException.class)
                .hasMessage("Page is too large.");
        verifyNoInteractions(groups, memberships, userLookup);
    }

    @Test
    void inactiveUserCannotListGroups()
    {
        when(userLookup.findActiveUserId("runner")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.listMyGroups("runner", 0, 20)).isInstanceOf(InactiveUserException.class);
    }

    private void targetHasCurrentRole(MembershipRole role)
    {
        when(memberships.findCurrentMembership(GROUP_ID, TARGET_ID))
                .thenReturn(Optional.of(membership(TARGET_ID, role)));
    }

    private void actingUserHasRole(MembershipRole role)
    {
        when(memberships.findCurrentMembership(GROUP_ID, USER_ID)).thenReturn(Optional.of(membership(USER_ID, role)));
        when(memberships.findCurrentMembers(GROUP_ID)).thenReturn(List.of(membership(USER_ID, role)));
        when(userLookup.findUserSummaries(anyCollection())).thenReturn(List.of(new UserSummary(USER_ID, "Ivan")));
    }

    /**
     * Stubs a valid, persisted group (version 0) founded by another user.
     */
    private Group validGroup(GroupVisibility visibility)
    {
        Group group = Group.create("Florbal Ostrava", "Weekly training", visibility, 30L, CREATED_AT);
        ReflectionTestUtils.setField(group, "id", GROUP_ID);
        ReflectionTestUtils.setField(group, "version", 0L);
        when(groups.findByIdAndValidTrue(GROUP_ID)).thenReturn(Optional.of(group));
        when(groups.findForMembershipChangeByIdAndValidTrue(GROUP_ID)).thenReturn(Optional.of(group));

        return group;
    }

    /**
     * Builds a current membership with any role; used for every role, including the owner.
     */
    private static Membership membership(long userId, MembershipRole role)
    {
        return membership(GROUP_ID, userId, role);
    }

    /**
     * Builds a current membership of a user in the given group.
     */
    private static Membership membership(long groupId, long userId, MembershipRole role)
    {
        Membership membership = Membership.owner(groupId, userId, CREATED_AT);
        ReflectionTestUtils.setField(membership, "role", role);

        return membership;
    }

    /**
     * Builds a valid persisted group with the given identifier.
     */
    private static Group persistedGroup(long id, String name, GroupVisibility visibility)
    {
        Group group = Group.create(name, null, visibility, 30L, CREATED_AT);
        ReflectionTestUtils.setField(group, "id", id);

        return group;
    }
}
