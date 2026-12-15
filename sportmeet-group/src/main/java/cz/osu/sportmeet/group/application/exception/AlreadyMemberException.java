package cz.osu.sportmeet.group.application.exception;

import org.jspecify.annotations.NullMarked;

/**
 * The user to be added already is an active member of the group.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public final class AlreadyMemberException extends RuntimeException
{
    /**
     * Creates an error indicating an existing active membership.
     */
    public AlreadyMemberException()
    {
        super("The user is already an active member of the group.");
    }
}
