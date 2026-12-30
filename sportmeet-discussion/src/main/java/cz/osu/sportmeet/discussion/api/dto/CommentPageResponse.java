package cz.osu.sportmeet.discussion.api.dto;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * REST representation of one page of comments.
 *
 * @param content    comments, newest first
 * @param nextCursor cursor of the next, older page, or null if there are no more comments
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record CommentPageResponse(List<CommentResponse> content, @Nullable String nextCursor)
{
}
