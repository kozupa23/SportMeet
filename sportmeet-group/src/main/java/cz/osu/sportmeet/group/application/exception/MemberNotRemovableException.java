package cz.osu.sportmeet.group.application.exception;

import org.jspecify.annotations.NullMarked;

/**
 * The member exists but must not be removed: the group owner is protected and other roles are removable
 * only as far as the removal matrix allows.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public final class MemberNotRemovableException extends RuntimeException
{
    private MemberNotRemovableException(String message)
    {
        super(message);
    }

    /**
     * Creates an error indicating an attempt to remove the group owner.
     *
     * @return the error
     */
    public static MemberNotRemovableException owner()
    {
        return new MemberNotRemovableException("The group owner cannot be removed.");
    }

    /**
     * Creates an error indicating that the member's role may not be removed by the acting user.
     *
     * @return the error
     */
    public static MemberNotRemovableException role()
    {
        return new MemberNotRemovableException("Members with this role cannot be removed.");
    }
}
