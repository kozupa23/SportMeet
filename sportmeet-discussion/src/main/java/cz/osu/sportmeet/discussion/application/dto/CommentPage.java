package cz.osu.sportmeet.discussion.application.dto;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * One page of one level of the comment tree of a thread.
 *
 * @param content    comments, newest first
 * @param nextCursor cursor of the next, older page, or null if there are no more comments
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record CommentPage(List<CommentView> content, @Nullable String nextCursor)
{
}
