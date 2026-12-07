package cz.osu.sportmeet.group.application.exception;

import org.jspecify.annotations.NullMarked;

/**
 * The user has no active membership in the group, but has an ended one, so the member was already removed
 * or has left.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public final class MembershipAlreadyEndedException extends RuntimeException
{
    /**
     * Creates an error indicating an already ended membership.
     */
    public MembershipAlreadyEndedException()
    {
        super("The membership has already ended.");
    }
}
