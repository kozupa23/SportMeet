package cz.osu.sportmeet.discussion.persistence.schema;

import lombok.experimental.UtilityClass;
import org.jspecify.annotations.NullMarked;

/**
 * Table and column names of discussion comments.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@UtilityClass
public class DiscussionCommentSchema
{
    public static final String TABLE_NAME = "T_DISCUSSION_COMMENT";
    public static final String ID = "ID";
    public static final String THREAD_ID = "THREAD_ID";
    public static final String AUTHOR_ID = "AUTHOR_ID";
    public static final String PARENT_ID = "PARENT_ID";
    public static final String CONTENT = "CONTENT";
    public static final String VALID = "VALID";
    public static final String VERSION = "VERSION";
}
