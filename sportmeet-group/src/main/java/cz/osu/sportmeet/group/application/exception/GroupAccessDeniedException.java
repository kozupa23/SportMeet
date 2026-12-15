package cz.osu.sportmeet.group.application.exception;

import org.jspecify.annotations.NullMarked;

/**
 * The user may see the group but lacks the role required for the requested operation.
 * Users who may not see the group at all get {@link GroupNotFoundException} instead, so nothing leaks.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public final class GroupAccessDeniedException extends RuntimeException
{
    /**
     * Creates an error indicating a missing permission.
     */
    public GroupAccessDeniedException()
    {
        super("You are not allowed to perform this operation on the group.");
    }
}
