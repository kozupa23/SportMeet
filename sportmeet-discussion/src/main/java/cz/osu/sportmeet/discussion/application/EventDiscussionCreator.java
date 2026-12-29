package cz.osu.sportmeet.discussion.application;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.discussion.persistence.entity.Discussion;
import cz.osu.sportmeet.discussion.persistence.repository.DiscussionRepository;
import cz.osu.sportmeet.event.api.lifecycle.EventCreated;
import org.jspecify.annotations.NullMarked;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the discussion of every new event. Runs synchronously inside the transaction that creates
 * the event, so the event and its discussion are committed or rolled back together.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@Component
public class EventDiscussionCreator
{
    private final DiscussionRepository discussionRepository;

    /**
     * Creates the listener.
     *
     * @param discussionRepository repository of discussions
     * @author Radek Smiga
     * @since 0.1.0
     */
    public EventDiscussionCreator(DiscussionRepository discussionRepository)
    {
        this.discussionRepository = Preconditions.checkNotNull(
                discussionRepository, "discussionRepository must not be null");
    }

    /**
     * Creates the discussion of a newly created event.
     *
     * @param event creation of the event
     * @author Radek Smiga
     * @since 0.1.0
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void on(EventCreated event)
    {
        Preconditions.checkNotNull(event, "event must not be null");

        discussionRepository.save(Discussion.forEvent(event.eventId(), event.authorId(), event.createdAt()));
    }
}
