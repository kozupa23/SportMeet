package cz.osu.sportmeet.group.domain;

import org.jspecify.annotations.NullMarked;

/**
 * What a group history entry records a change of.
 * Values must match {@code CK_T_GROUP_HISTORY_ATTRIBUTE} in the database.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public enum GroupHistoryAttribute
{
    /**
     * Group name.
     */
    NAME,

    /**
     * Group description.
     */
    DESCRIPTION,

    /**
     * Group visibility.
     */
    VISIBILITY,

    /**
     * Technical validity of the group (invalidation and reactivation, a later story).
     */
    VALID,

    /**
     * Status of a member's membership; joining is recorded as null to ACTIVE, leaving is a later story.
     */
    MEMBERSHIP_STATUS,

    /**
     * Role of a member; joining is recorded as null to the role, role changes are a later story.
     */
    MEMBERSHIP_ROLE;

    /**
     * Returns whether the change concerns a particular member rather than the group itself.
     *
     * @return true for membership changes, which must identify the affected member
     */
    public boolean concernsMember()
    {
        return this == MEMBERSHIP_STATUS || this == MEMBERSHIP_ROLE;
    }
}
