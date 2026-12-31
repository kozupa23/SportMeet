package cz.osu.sportmeet.discussion.application.dto;

import cz.osu.sportmeet.common.application.PageResult;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Discussion of a group with one page of its threads.
 *
 * @param groupId      group identifier
 * @param discussionId discussion identifier, or null if the group has no valid discussion
 *                     (it was founded before discussions were created with groups)
 * @param threads      requested page of threads, newest first
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record GroupDiscussion(Long groupId, @Nullable Long discussionId, PageResult<ThreadSummary> threads)
{
}
