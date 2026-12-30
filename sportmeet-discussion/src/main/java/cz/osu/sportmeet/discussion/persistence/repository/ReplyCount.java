package cz.osu.sportmeet.discussion.persistence.repository;

import org.jspecify.annotations.NullMarked;

/**
 * Number of valid direct replies of one comment.
 *
 * @param parentId identifier of the comment
 * @param count    number of its valid direct replies
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record ReplyCount(Long parentId, long count)
{
}
