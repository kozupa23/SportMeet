package cz.osu.sportmeet.discussion.application;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.discussion.persistence.entity.Discussion;
import cz.osu.sportmeet.discussion.persistence.repository.DiscussionRepository;
import cz.osu.sportmeet.group.api.lifecycle.GroupCreated;
import org.jspecify.annotations.NullMarked;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the discussion of every new group. Runs synchronously inside the transaction that creates
 * the group, so the group and its discussion are committed or rolled back together.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@Component
public class GroupDiscussionCreator
{
    private final DiscussionRepository discussionRepository;

    /**
     * Creates the listener.
     *
     * @param discussionRepository repository of discussions
     * @author Radek Smiga
     * @since 0.1.0
     */
    public GroupDiscussionCreator(DiscussionRepository discussionRepository)
    {
        this.discussionRepository = Preconditions.checkNotNull(
                discussionRepository, "discussionRepository must not be null");
    }

    /**
     * Creates the discussion of a newly created group.
     *
     * @param event creation of the group
     * @author Radek Smiga
     * @since 0.1.0
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void on(GroupCreated event)
    {
        Preconditions.checkNotNull(event, "event must not be null");

        discussionRepository.save(Discussion.forGroup(event.groupId(), event.creatorId(), event.createdAt()));
    }
}
