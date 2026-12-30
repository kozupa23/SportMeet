package cz.osu.sportmeet.discussion.application.dto;

import cz.osu.sportmeet.user.api.lookup.UserSummary;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.time.OffsetDateTime;

/**
 * One comment or reply of a thread.
 *
 * @param id         comment identifier
 * @param threadId   thread identifier
 * @param parentId   identifier of the comment being replied to, or null for a top-level comment
 * @param content    stored text, unchanged
 * @param author     comment author
 * @param createdAt  creation time
 * @param replyCount number of valid direct replies
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record CommentView(Long id, Long threadId, @Nullable Long parentId, String content, UserSummary author,
                          OffsetDateTime createdAt, long replyCount)
{
}
