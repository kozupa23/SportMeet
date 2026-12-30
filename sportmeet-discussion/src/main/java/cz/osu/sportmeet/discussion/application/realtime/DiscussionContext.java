package cz.osu.sportmeet.discussion.application.realtime;

import com.google.common.base.Preconditions;
import org.jspecify.annotations.NullMarked;

/**
 * Address of a discussion for routing new comments to open streams. It grants no access.
 *
 * @param type kind of the owner of the discussion
 * @param id   identifier of the owner, for example of the event
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record DiscussionContext(DiscussionContextType type, Long id)
{
    /**
     * Checks that both parts were provided.
     *
     * @author Radek Smiga
     * @since 0.1.0
     */
    public DiscussionContext
    {
        Preconditions.checkNotNull(type, "type must not be null");
        Preconditions.checkNotNull(id, "id must not be null");
    }
}
