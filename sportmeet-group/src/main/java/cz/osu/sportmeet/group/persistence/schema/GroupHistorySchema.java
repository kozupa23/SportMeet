package cz.osu.sportmeet.group.persistence.schema;

import lombok.experimental.UtilityClass;
import org.jspecify.annotations.NullMarked;

/**
 * Database identifiers of the group change history.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@UtilityClass
public class GroupHistorySchema
{
    public static final String TABLE_NAME = "T_GROUP_HISTORY";
    public static final String ID = "ID";
    public static final String GROUP_ID = "GROUP_ID";
    public static final String MEMBERSHIP_ID = "MEMBERSHIP_ID";
    public static final String MEMBER_USER_ID = "MEMBER_USER_ID";
    public static final String ATTRIBUTE_NAME = "ATTRIBUTE_NAME";
    public static final String OLD_VALUE = "OLD_VALUE";
    public static final String NEW_VALUE = "NEW_VALUE";
    public static final String CHANGED_BY = "CHANGED_BY";
    public static final String CHANGED_BY_TYPE = "CHANGED_BY_TYPE";
    public static final String CHANGED_AT = "CHANGED_AT";
}
