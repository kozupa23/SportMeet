package cz.osu.sportmeet.group.application.exception;

import org.jspecify.annotations.NullMarked;

/**
 * The group was changed by someone else after the client read it, or concurrently with this request.
 * The client should reload the group and repeat the change.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public final class ConcurrentGroupModificationException extends RuntimeException
{
    private static final String MESSAGE = "The group was changed in the meantime. Reload it and try again.";

    /**
     * Creates an error for a change based on an outdated version of the group.
     */
    public ConcurrentGroupModificationException()
    {
        super(MESSAGE);
    }

    /**
     * Creates an error for a conflicting concurrent change detected by the database.
     *
     * @param cause underlying optimistic locking failure
     */
    public ConcurrentGroupModificationException(Throwable cause)
    {
        super(MESSAGE, cause);
    }
}
