package cz.osu.sportmeet.group.application.exception;

import org.jspecify.annotations.NullMarked;

/**
 * The user has no valid membership in the group, so there is nothing to remove.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public final class MemberNotFoundException extends RuntimeException
{
    /**
     * Creates an error indicating a missing membership.
     */
    public MemberNotFoundException()
    {
        super("The user is not a member of the group.");
    }
}
