package cz.osu.sportmeet.group.api.access;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.group.application.GroupAccess;
import cz.osu.sportmeet.group.application.exception.GroupNotFoundException;
import cz.osu.sportmeet.group.application.exception.InactiveUserException;
import cz.osu.sportmeet.group.domain.MembershipRole;
import cz.osu.sportmeet.group.persistence.entity.Group;
import cz.osu.sportmeet.group.persistence.repository.GroupRepository;
import org.jspecify.annotations.NullMarked;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Checks event creation and read permissions without exposing group persistence to the event module.
 * Uses the same group-version conflict protocol as membership changes.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@Service
public class GroupEventAccessFacadeImpl implements GroupEventAccessFacade
{
    private final GroupRepository groupRepository;
    private final GroupAccess groupAccess;

    /**
     * Initializes event access checks.
     *
     * @param groupRepository group persistence
     * @param groupAccess     active user and membership resolver
     */
    public GroupEventAccessFacadeImpl(GroupRepository groupRepository, GroupAccess groupAccess)
    {
        this.groupRepository = Preconditions.checkNotNull(groupRepository, "groupRepository must not be null");
        this.groupAccess = Preconditions.checkNotNull(groupAccess, "groupAccess must not be null");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Long requireEventCreationPermission(String login, Long groupId)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");

        Long authorId;
        try
        {
            authorId = groupAccess.activeUserId(login);
        } catch (InactiveUserException exception)
        {
            throw new EventActorInactiveException();
        }
        Group group = groupRepository.findForMembershipChangeByIdAndValidTrue(groupId)
                .orElseThrow(EventGroupNotFoundException::new);
        MembershipRole role;
        try
        {
            role = groupAccess.visibleRole(group, authorId)
                    .orElseThrow(EventGroupAccessDeniedException::new);
        } catch (GroupNotFoundException exception)
        {
            throw new EventGroupNotFoundException();
        }
        if (role != MembershipRole.OWNER && role != MembershipRole.SECONDARY_OWNER)
        {
            throw new EventGroupAccessDeniedException();
        }

        return authorId;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public void requireEventReadPermission(String login, Long groupId)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");

        Long userId;
        try
        {
            userId = groupAccess.activeUserId(login);
        } catch (InactiveUserException exception)
        {
            throw new EventActorInactiveException();
        }
        Group group = groupRepository.findByIdAndValidTrue(groupId)
                .orElseThrow(EventGroupNotFoundException::new);
        try
        {
            groupAccess.visibleRole(group, userId).orElseThrow(() -> new EventGroupAccessDeniedException("Event reading is not permitted."));
        } catch (GroupNotFoundException exception)
        {
            throw new EventGroupNotFoundException();
        }
    }
}
