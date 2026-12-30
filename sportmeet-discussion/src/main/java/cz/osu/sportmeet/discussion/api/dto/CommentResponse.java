package cz.osu.sportmeet.discussion.api.dto;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.time.OffsetDateTime;

/**
 * REST representation of one comment or reply.
 *
 * @param id         comment identifier
 * @param threadId   thread identifier
 * @param parentId   identifier of the comment being replied to, or null for a top-level comment
 * @param content    stored plain text, unchanged
 * @param author     comment author
 * @param createdAt  creation time in UTC
 * @param replyCount number of valid direct replies
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record CommentResponse(Long id, Long threadId, @Nullable Long parentId, String content, AuthorResponse author,
                              OffsetDateTime createdAt, long replyCount)
{
}
