package cz.osu.sportmeet.discussion.api.dto;

import cz.osu.sportmeet.common.api.PageResponse;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * REST representation of the discussion of a group.
 *
 * @param groupId      group identifier
 * @param discussionId discussion identifier, or null if the group has no valid discussion
 *                     (it was founded before discussions were created with groups)
 * @param threads      requested page of threads, newest first
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record GroupDiscussionResponse(Long groupId, @Nullable Long discussionId, PageResponse<ThreadResponse> threads)
{
}
