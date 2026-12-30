package cz.osu.sportmeet.group.application;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.group.api.access.GroupAccessLevel;
import cz.osu.sportmeet.group.api.access.GroupMembershipLookupFacade;
import cz.osu.sportmeet.group.domain.GroupVisibility;
import cz.osu.sportmeet.group.persistence.entity.Group;
import cz.osu.sportmeet.group.persistence.repository.GroupRepository;
import org.jspecify.annotations.NullMarked;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Reads group and membership state for other modules without changing anything.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@Service
public class GroupMembershipLookupFacadeImpl implements GroupMembershipLookupFacade
{
    private final GroupRepository groupRepository;
    private final GroupAccess groupAccess;

    /**
     * Creates the lookup facade.
     *
     * @param groupRepository group persistence
     * @param groupAccess     helper resolving the current membership role
     */
    public GroupMembershipLookupFacadeImpl(GroupRepository groupRepository, GroupAccess groupAccess)
    {
        this.groupRepository = Preconditions.checkNotNull(groupRepository, "groupRepository must not be null");
        this.groupAccess = Preconditions.checkNotNull(groupAccess, "groupAccess must not be null");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public GroupAccessLevel findAccessLevel(Long groupId, Long userId)
    {
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(userId, "userId must not be null");

        Optional<Group> group = groupRepository.findByIdAndValidTrue(groupId);
        if (group.isEmpty())
        {
            return GroupAccessLevel.UNAVAILABLE;
        }
        if (groupAccess.currentRole(groupId, userId).isPresent())
        {
            return GroupAccessLevel.MEMBER;
        }

        return group.get().getVisibility() == GroupVisibility.PUBLIC
                ? GroupAccessLevel.PUBLIC_NON_MEMBER
                : GroupAccessLevel.PRIVATE_NON_MEMBER;
    }
}
