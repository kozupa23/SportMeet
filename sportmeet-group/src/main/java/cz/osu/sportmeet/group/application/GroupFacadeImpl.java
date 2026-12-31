package cz.osu.sportmeet.group.application;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.common.application.InvalidInputException;
import cz.osu.sportmeet.common.application.PageResult;
import cz.osu.sportmeet.common.application.TextInput;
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
import cz.osu.sportmeet.group.application.exception.MemberNotFoundException;
import cz.osu.sportmeet.group.application.exception.MemberNotRemovableException;
import cz.osu.sportmeet.group.application.exception.MembershipAlreadyEndedException;
import cz.osu.sportmeet.group.application.exception.UnknownUserException;
import cz.osu.sportmeet.group.application.validation.GroupValidator;
import cz.osu.sportmeet.group.domain.GroupVisibility;
import cz.osu.sportmeet.group.domain.MembershipRole;
import cz.osu.sportmeet.group.persistence.entity.Group;
import cz.osu.sportmeet.group.persistence.entity.Membership;
import cz.osu.sportmeet.group.persistence.repository.GroupRepository;
import cz.osu.sportmeet.group.persistence.repository.MembershipRepository;
import cz.osu.sportmeet.user.api.lookup.UserLookupFacade;
import cz.osu.sportmeet.user.api.lookup.UserSummary;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.text.Collator;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Implements group use cases provided by {@link GroupFacade}.
 * Coordinates access checks, validation and persistence of groups and memberships.
 * Group history is written by {@link GroupHistoryRecorder} from domain events published when a group
 * or a membership is saved.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@Service
public class GroupFacadeImpl implements GroupFacade
{
    static final int MAX_PAGE_SIZE = 100;

    private static final Locale CZECH = Locale.forLanguageTag("cs-CZ");

    /** Roles allowed to add members to a group. */
    private static final Set<MembershipRole> MEMBER_MANAGERS =
            EnumSet.of(MembershipRole.OWNER, MembershipRole.SECONDARY_OWNER);

    /**
     * Removal matrix: which roles of members each role may remove. Roles without an entry may remove nobody.
     * Other combinations (owner removing a secondary owner, secondary owner removing anyone) wait for decision D-03.
     * Protection of the owner is a separate check in {@code removeMember} so that no change here can lift it.
     */
    private static final Map<MembershipRole, Set<MembershipRole>> REMOVABLE_ROLES =
            Map.of(MembershipRole.OWNER, EnumSet.of(MembershipRole.MEMBER));

    private final GroupRepository groupRepository;
    private final MembershipRepository membershipRepository;
    private final GroupValidator groupValidator;
    private final GroupAccess groupAccess;
    private final UserLookupFacade userLookupFacade;
    private final ApplicationEventPublisher events;

    /**
     * Initializes the facade with its required dependencies.
     *
     * @param groupRepository      repository for groups
     * @param membershipRepository repository for memberships
     * @param groupValidator       validator and normalizer of group data
     * @param groupAccess          resolver of the acting user and their role in a group
     * @param userLookupFacade     user-module contract providing members' identification
     * @param events               publisher telling other modules about new groups
     */
    public GroupFacadeImpl(GroupRepository groupRepository, MembershipRepository membershipRepository,
                           GroupValidator groupValidator, GroupAccess groupAccess, UserLookupFacade userLookupFacade,
                           ApplicationEventPublisher events)
    {
        this.groupRepository = Preconditions.checkNotNull(groupRepository, "groupRepository must not be null");
        this.membershipRepository = Preconditions.checkNotNull(
                membershipRepository, "membershipRepository must not be null");
        this.groupValidator = Preconditions.checkNotNull(groupValidator, "groupValidator must not be null");
        this.groupAccess = Preconditions.checkNotNull(groupAccess, "groupAccess must not be null");
        this.userLookupFacade = Preconditions.checkNotNull(userLookupFacade, "userLookupFacade must not be null");
        this.events = Preconditions.checkNotNull(events, "events must not be null");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public CreatedGroup createGroup(String login, CreateGroupInput input)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(input, "input must not be null");

        // Only users with an active account may found groups (AC1). The account is checked before the business
        // validation below; Bean Validation of the request has already run in the controller.
        Long creatorId = groupAccess.activeUserId(login);

        String name = groupValidator.normalizeName(input.name());
        String description = groupValidator.normalizeDescription(input.description());
        GroupVisibility visibility = groupValidator.resolveVisibility(input.visibility());
        OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC);

        // IDENTITY keys are generated by the INSERT, so the group has its ID right after save.
        Group group = groupRepository.save(Group.create(name, description, visibility, creatorId, createdAt));
        // If this fails, the surrounding transaction also rolls back the group: no group without an owner.
        membershipRepository.save(Membership.owner(group.getId(), creatorId, createdAt));
        // Published last: a listener finds the whole group, and its failure cancels the group as well.
        events.publishEvent(new GroupCreated(group.getId(), creatorId, createdAt));

        return new CreatedGroup(group.getId(), group.getName(), group.getDescription(), group.getVisibility());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public GroupDetail getGroup(String login, Long groupId)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");

        Long userId = groupAccess.activeUserId(login);
        // Invalidated groups are not available for regular use (US-04-02 AC9).
        Group group = groupRepository.findByIdAndValidTrue(groupId).orElseThrow(GroupNotFoundException::new);
        Optional<MembershipRole> myRole = groupAccess.visibleRole(group, userId);

        // Only current members see the member list; a non-member sees basic data of a public group.
        return myRole.map(role -> detail(group, role, currentMembers(groupId)))
                .orElseGet(() -> detail(group, null, null));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public GroupDetail updateGroup(String login, Long groupId, UpdateGroupInput input)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(input, "input must not be null");

        Long userId = groupAccess.activeUserId(login);
        Group group = groupRepository.findByIdAndValidTrue(groupId).orElseThrow(GroupNotFoundException::new);
        // Users who may not see the group get 404 from visibleRole; those who see it but are not the owner get 403.
        MembershipRole role = groupAccess.visibleRole(group, userId).orElseThrow(GroupAccessDeniedException::new);
        if (role != MembershipRole.OWNER)
        {
            throw new GroupAccessDeniedException();
        }

        InvalidInputException.check(
                input.name() != null || input.description() != null || input.visibility() != null,
                "At least one group attribute must be provided.");
        @Nullable String name = input.name() == null ? null : groupValidator.normalizeName(input.name());
        boolean descriptionProvided = input.description() != null;
        // A provided description replaces the current one; a blank one removes it (normalizes to null).
        @Nullable String description = descriptionProvided
                ? groupValidator.normalizeDescription(input.description())
                : null;

        // The change must be based on the current version, otherwise a newer change made after the client
        // read the group would be silently overwritten (US-04-03 AC8, AC9).
        if (!input.version().equals(group.getVersion()))
        {
            throw new ConcurrentGroupModificationException();
        }

        OffsetDateTime changedAt = OffsetDateTime.now(ZoneOffset.UTC);
        boolean changed = false;
        if (name != null)
        {
            changed |= group.changeName(name, changedAt, userId, DataInfoObjectType.USER);
        }
        if (descriptionProvided)
        {
            changed |= group.changeDescription(description, changedAt, userId, DataInfoObjectType.USER);
        }
        if (input.visibility() != null)
        {
            changed |= group.changeVisibility(input.visibility(), changedAt, userId, DataInfoObjectType.USER);
        }

        if (changed)
        {
            saveAndDetectConflicts(group);
        }

        return detail(group, role, currentMembers(groupId));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public GroupDetail addMember(String login, Long groupId, AddMemberInput input)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(input, "input must not be null");

        Long userId = groupAccess.activeUserId(login);
        // Optimistic load: the group version is forced up (and checked) at commit, so concurrent membership
        // changes of this group cannot both succeed (US-04-04 AC12).
        Group group = groupRepository.findForMembershipChangeByIdAndValidTrue(groupId)
                .orElseThrow(GroupNotFoundException::new);
        // Users who may not see the group get 404 from visibleRole; those who see it but may not add get 403.
        MembershipRole role = groupAccess.visibleRole(group, userId).orElseThrow(GroupAccessDeniedException::new);
        if (!MEMBER_MANAGERS.contains(role))
        {
            throw new GroupAccessDeniedException();
        }

        // The login is looked up only after the permission check so that outsiders cannot probe which logins exist.
        // A control character (e.g. NUL) would make PostgreSQL fail the query, so such a login is simply unknown.
        // Surrounding whitespace is stripped first because the user module normalizes it away anyway.
        if (TextInput.containsControlCharacter(input.login().strip(), false))
        {
            throw new UnknownUserException();
        }
        Long targetId = userLookupFacade.findActiveUserId(input.login()).orElseThrow(UnknownUserException::new);
        if (membershipRepository.findCurrentMembership(groupId, targetId).isPresent())
        {
            throw new AlreadyMemberException();
        }

        try
        {
            membershipRepository.save(
                    Membership.member(groupId, targetId, userId, OffsetDateTime.now(ZoneOffset.UTC)));
        } catch (DataIntegrityViolationException exception)
        {
            // On PostgreSQL the partial unique index on active memberships may catch a concurrent insert
            // before the version check at commit does; both are the same kind of conflict.
            // Any other integrity failure (history write, foreign key) is a real error and stays one.
            if (isUniqueViolation(exception))
            {
                throw new ConcurrentGroupModificationException(exception);
            }
            throw exception;
        }

        // The forced increment raises the version at commit by exactly one: either the commit succeeds and
        // this is the version a following read returns, or the request ends with 409.
        Long versionAfterCommit = Preconditions.checkNotNull(group.getVersion(),
                "A persisted group must have a version") + 1;

        return detail(group, role, currentMembers(groupId), versionAfterCommit);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public GroupDetail removeMember(String login, Long groupId, Long memberUserId)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(memberUserId, "memberUserId must not be null");

        Long userId = groupAccess.activeUserId(login);
        // Optimistic load, same as when adding: concurrent membership changes of one group cannot both succeed.
        Group group = groupRepository.findForMembershipChangeByIdAndValidTrue(groupId)
                .orElseThrow(GroupNotFoundException::new);
        // Users who may not see the group get 404 from visibleRole; those who see it but may remove nobody get 403.
        MembershipRole role = groupAccess.visibleRole(group, userId).orElseThrow(GroupAccessDeniedException::new);
        Set<MembershipRole> removable = REMOVABLE_ROLES.getOrDefault(role, Set.of());
        if (removable.isEmpty())
        {
            throw new GroupAccessDeniedException();
        }

        // The target is looked up only after the permission check so that outsiders cannot probe memberships.
        Optional<Membership> current = membershipRepository.findCurrentMembership(groupId, memberUserId);
        if (current.isEmpty())
        {
            throw membershipRepository.hasEndedMembership(groupId, memberUserId)
                    ? new MembershipAlreadyEndedException()
                    : new MemberNotFoundException();
        }
        Membership membership = current.get();
        if (membership.getRole() == MembershipRole.OWNER)
        {
            throw MemberNotRemovableException.owner();
        }
        if (!removable.contains(membership.getRole()))
        {
            throw MemberNotRemovableException.role();
        }

        membership.end(OffsetDateTime.now(ZoneOffset.UTC), userId);
        // Saved through the repository so that the history event is published.
        membershipRepository.save(membership);

        // The forced increment raises the version at commit by exactly one (see addMember).
        Long versionAfterCommit = Preconditions.checkNotNull(group.getVersion(),
                "A persisted group must have a version") + 1;

        return detail(group, role, currentMembers(groupId), versionAfterCommit);
    }

    /**
     * Tells whether the failure was caused by a unique constraint violation (SQL state 23505, used by both
     * PostgreSQL and H2). In practice only the partial unique index on active memberships can be violated by the
     * membership insert; any other integrity failure must not be reported as a concurrent change.
     */
    private static boolean isUniqueViolation(Throwable exception)
    {
        @Nullable Throwable current = exception;
        while (current != null)
        {
            if (current instanceof SQLException sql && "23505".equals(sql.getSQLState()))
            {
                return true;
            }
            current = current.getCause();
        }

        return false;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public PageResult<MyGroup> listMyGroups(String login, int page, int size)
    {
        Preconditions.checkNotNull(login, "login must not be null");

        // Paging is validated before the account check, like the user history.
        InvalidInputException.check(page >= 0, "Page must not be negative.");
        InvalidInputException.check(size >= 1 && size <= MAX_PAGE_SIZE, "Page size must be between 1 and 100.");
        // Spring Data computes the offset as page * size and fails for an offset above Integer.MAX_VALUE.
        InvalidInputException.check(page <= Integer.MAX_VALUE / size, "Page is too large.");

        Long userId = groupAccess.activeUserId(login);
        Map<Long, MembershipRole> roles = new HashMap<>();
        for (Membership membership : membershipRepository.findCurrentMembershipsOfUser(userId))
        {
            // Duplicate current memberships are inconsistent data; the first one wins instead of failing.
            roles.putIfAbsent(membership.getGroupId(), membership.getRole());
        }
        if (roles.isEmpty())
        {
            return new PageResult<>(List.of(), page, size, 0, 0);
        }

        PageRequest ordered = PageRequest.of(page, size, Sort.by(Sort.Order.asc("name"), Sort.Order.asc("id")));
        Page<Group> result = groupRepository.findByIdInAndValidTrue(roles.keySet(), ordered);

        List<MyGroup> content = result.getContent().stream()
                .map(group -> new MyGroup(group.getId(), group.getName(), group.getVisibility(),
                        roles.get(group.getId())))
                .toList();

        return new PageResult<>(content, result.getNumber(), result.getSize(), result.getTotalElements(),
                result.getTotalPages());
    }

    /**
     * Saves the group, which publishes its domain events and so records history, and flushes so that
     * a concurrent change of the same row (detected by {@code @Version}) surfaces inside this method.
     */
    private void saveAndDetectConflicts(Group group)
    {
        try
        {
            groupRepository.saveAndFlush(group);
        } catch (OptimisticLockingFailureException exception)
        {
            throw new ConcurrentGroupModificationException(exception);
        }
    }

    /**
     * Lists current members ordered by role (owner first) and then by name using Czech collation.
     * All members' identification is loaded in one query instead of one query per member.
     */
    private List<GroupMember> currentMembers(Long groupId)
    {
        List<Membership> memberships = membershipRepository.findCurrentMembers(groupId);
        Map<Long, UserSummary> users = userLookupFacade
                .findUserSummaries(memberships.stream().map(Membership::getUserId).toList())
                .stream()
                .collect(Collectors.toMap(UserSummary::id, Function.identity()));

        Collator czech = Collator.getInstance(CZECH);

        return memberships.stream()
                .map(membership -> member(membership, users))
                .sorted(Comparator.comparing(GroupMember::role)
                        .thenComparing(GroupMember::displayName, czech)
                        .thenComparing(GroupMember::userId))
                .toList();
    }

    private static GroupMember member(Membership membership, Map<Long, UserSummary> users)
    {
        UserSummary user = users.get(membership.getUserId());
        // A foreign key guarantees the user exists; a missing one means inconsistent data, not a client error.
        Preconditions.checkState(user != null, "Member user %s does not exist", membership.getUserId());

        return new GroupMember(user.id(), user.displayName(), membership.getRole());
    }

    private static GroupDetail detail(Group group, @Nullable MembershipRole myRole,
                                      @Nullable List<GroupMember> members)
    {
        Long version = Preconditions.checkNotNull(group.getVersion(), "A persisted group must have a version");

        return detail(group, myRole, members, version);
    }

    private static GroupDetail detail(Group group, @Nullable MembershipRole myRole,
                                      @Nullable List<GroupMember> members, Long version)
    {
        return new GroupDetail(group.getId(), group.getName(), group.getDescription(), group.getVisibility(),
                version, myRole, members);
    }
}
