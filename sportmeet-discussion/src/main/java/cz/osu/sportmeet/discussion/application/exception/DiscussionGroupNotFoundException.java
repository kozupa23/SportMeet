package cz.osu.sportmeet.discussion.application.exception;

import org.jspecify.annotations.NullMarked;

/**
 * The group does not exist, has been invalidated or is private and hidden from the user; the cases are
 * indistinguishable on purpose.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public final class DiscussionGroupNotFoundException extends RuntimeException
{
    /**
     * Creates an error indicating an unavailable group.
     */
    public DiscussionGroupNotFoundException()
    {
        super("Group not found.");
    }
}
