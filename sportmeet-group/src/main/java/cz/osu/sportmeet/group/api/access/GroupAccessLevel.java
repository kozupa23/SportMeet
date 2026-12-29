package cz.osu.sportmeet.group.api.access;

import org.jspecify.annotations.NullMarked;

/**
 * Relation of a user to a group, as far as access of other modules is concerned, both for reading and for writing.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public enum GroupAccessLevel
{
    /**
     * The user currently belongs to the valid group, in any role and regardless of its visibility.
     */
    MEMBER,

    /**
     * The group is valid and public, but the user is not its current member.
     */
    PUBLIC_NON_MEMBER,

    /**
     * The group is valid and private, and the user is not its current member.
     */
    PRIVATE_NON_MEMBER,

    /**
     * The group does not exist or has been invalidated.
     */
    UNAVAILABLE
}
