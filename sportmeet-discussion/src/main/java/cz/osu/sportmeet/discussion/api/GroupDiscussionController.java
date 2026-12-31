package cz.osu.sportmeet.discussion.api;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.discussion.api.dto.CreateThreadRequest;
import cz.osu.sportmeet.discussion.api.dto.ThreadResponse;
import cz.osu.sportmeet.discussion.application.DiscussionFacade;
import org.jspecify.annotations.NullMarked;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.security.Principal;

/**
 * Exposes founding threads in the discussion of a group. The discussion is always the one of the group in the
 * address and the acting user is always taken from the authenticated session, never from the request body.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@RestController
@RequestMapping("/api/v1/groups/{groupId}/discussion")
public final class GroupDiscussionController
{
    private final DiscussionFacade discussionFacade;

    /**
     * Initializes the controller with the discussion facade.
     *
     * @param discussionFacade application contract for discussions
     * @author Radek Smiga
     * @since 0.1.0
     */
    public GroupDiscussionController(DiscussionFacade discussionFacade)
    {
        this.discussionFacade = Preconditions.checkNotNull(discussionFacade, "discussionFacade must not be null");
    }

    /**
     * Founds a thread in the discussion of a group.
     *
     * @param groupId   group identifier
     * @param request   title of the thread
     * @param principal signed-in user, who becomes the author
     * @return HTTP 201 response containing the new thread and its location
     * @author Radek Smiga
     * @since 0.1.0
     */
    @PostMapping("/threads")
    public ResponseEntity<ThreadResponse> createThread(@PathVariable Long groupId,
                                                       @RequestBody CreateThreadRequest request,
                                                       Principal principal)
    {
        ThreadResponse thread = DiscussionApiMapper.toResponse(
                discussionFacade.createGroupThread(principal.getName(), groupId, request.title()));
        URI location = URI.create("/api/v1/groups/" + groupId + "/discussion/threads/" + thread.id());

        return ResponseEntity.created(location).body(thread);
    }
}
