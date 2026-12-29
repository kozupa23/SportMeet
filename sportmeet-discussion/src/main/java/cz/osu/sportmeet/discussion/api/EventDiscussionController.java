package cz.osu.sportmeet.discussion.api;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.discussion.api.dto.CommentPageResponse;
import cz.osu.sportmeet.discussion.api.dto.CommentResponse;
import cz.osu.sportmeet.discussion.api.dto.CreateCommentRequest;
import cz.osu.sportmeet.discussion.api.dto.CreateThreadRequest;
import cz.osu.sportmeet.discussion.api.dto.EventDiscussionResponse;
import cz.osu.sportmeet.discussion.api.dto.ThreadResponse;
import cz.osu.sportmeet.discussion.application.DiscussionFacade;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.security.Principal;

/**
 * Exposes reading of event discussions, founding their threads, commenting in them and replying to comments.
 * The acting user is always taken from the authenticated session, never from the request.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@RestController
@RequestMapping("/api/v1/groups/{groupId}/events/{eventId}/discussion")
public final class EventDiscussionController
{
    private final DiscussionFacade discussionFacade;

    /**
     * Initializes the controller with the discussion facade.
     *
     * @param discussionFacade application contract for discussions
     */
    public EventDiscussionController(DiscussionFacade discussionFacade)
    {
        this.discussionFacade = Preconditions.checkNotNull(discussionFacade, "discussionFacade must not be null");
    }

    /**
     * Returns the discussion of an event with one page of its threads, newest first.
     *
     * @param groupId   organizing group
     * @param eventId   event identifier
     * @param page      zero-based page index
     * @param size      page size, 1 to 100
     * @param principal signed-in user
     * @return HTTP 200 response containing the discussion
     */
    @GetMapping
    public ResponseEntity<EventDiscussionResponse> getEventDiscussion(@PathVariable Long groupId,
                                                                      @PathVariable Long eventId,
                                                                      @RequestParam(defaultValue = "0") int page,
                                                                      @RequestParam(defaultValue = "20") int size,
                                                                      Principal principal)
    {
        return ResponseEntity.ok(DiscussionApiMapper.toResponse(
                discussionFacade.getEventDiscussion(principal.getName(), groupId, eventId, page, size)));
    }

    /**
     * Founds a thread in the discussion of an event.
     *
     * @param groupId   organizing group
     * @param eventId   event identifier
     * @param request   title of the thread
     * @param principal signed-in user, who becomes the author
     * @return HTTP 201 response containing the new thread and its location
     * @author Radek Smiga
     * @since 0.1.0
     */
    @PostMapping("/threads")
    public ResponseEntity<ThreadResponse> createThread(@PathVariable Long groupId,
                                                       @PathVariable Long eventId,
                                                       @RequestBody CreateThreadRequest request,
                                                       Principal principal)
    {
        ThreadResponse thread = DiscussionApiMapper.toResponse(
                discussionFacade.createThread(principal.getName(), groupId, eventId, request.title()));
        URI location = URI.create(
                "/api/v1/groups/" + groupId + "/events/" + eventId + "/discussion/threads/" + thread.id());

        return ResponseEntity.created(location).body(thread);
    }

    /**
     * Returns one level of the comment tree of a thread, newest first: the top-level comments, or with
     * {@code parentId} the direct replies of that comment.
     *
     * @param groupId   organizing group
     * @param eventId   event identifier
     * @param threadId  thread identifier
     * @param parentId  comment whose replies are requested, may be absent
     * @param cursor    cursor returned with the previous page, may be absent
     * @param size      page size, 1 to 100
     * @param principal signed-in user
     * @return HTTP 200 response containing the page of comments
     */
    @GetMapping("/threads/{threadId}/comments")
    public ResponseEntity<CommentPageResponse> listComments(@PathVariable Long groupId,
                                                            @PathVariable Long eventId,
                                                            @PathVariable Long threadId,
                                                            @RequestParam(required = false) @Nullable Long parentId,
                                                            @RequestParam(required = false) @Nullable String cursor,
                                                            @RequestParam(defaultValue = "20") int size,
                                                            Principal principal)
    {
        return ResponseEntity.ok(DiscussionApiMapper.toResponse(discussionFacade.listComments(principal.getName(),
                groupId, eventId, threadId, parentId, cursor, size)));
    }

    /**
     * Adds a top-level comment to a thread. The response has no {@code Location}, because a single comment cannot be
     * requested; it is returned by {@link #listComments}.
     *
     * @param groupId   organizing group
     * @param eventId   event identifier
     * @param threadId  thread identifier
     * @param request   text of the comment
     * @param principal signed-in user, who becomes the author
     * @return HTTP 201 response containing the new comment
     * @author Radek Smiga
     * @since 0.1.0
     */
    @PostMapping("/threads/{threadId}/comments")
    public ResponseEntity<CommentResponse> createComment(@PathVariable Long groupId,
                                                         @PathVariable Long eventId,
                                                         @PathVariable Long threadId,
                                                         @RequestBody CreateCommentRequest request,
                                                         Principal principal)
    {
        return ResponseEntity.status(HttpStatus.CREATED).body(DiscussionApiMapper.toResponse(
                discussionFacade.createComment(principal.getName(), groupId, eventId, threadId, request.content())));
    }

    /**
     * Adds a reply to a comment. The comment being replied to is given only by the URL, never by the body, so that
     * a reply cannot turn into a top-level comment. As for a comment, the response has no {@code Location}.
     *
     * @param groupId   organizing group
     * @param eventId   event identifier
     * @param threadId  thread identifier
     * @param commentId comment being replied to; it may itself be a reply
     * @param request   text of the reply
     * @param principal signed-in user, who becomes the author
     * @return HTTP 201 response containing the new reply
     * @author Radek Smiga
     * @since 0.1.0
     */
    @PostMapping("/threads/{threadId}/comments/{commentId}/replies")
    public ResponseEntity<CommentResponse> createReply(@PathVariable Long groupId,
                                                       @PathVariable Long eventId,
                                                       @PathVariable Long threadId,
                                                       @PathVariable Long commentId,
                                                       @RequestBody CreateCommentRequest request,
                                                       Principal principal)
    {
        return ResponseEntity.status(HttpStatus.CREATED).body(DiscussionApiMapper.toResponse(
                discussionFacade.createReply(principal.getName(), groupId, eventId, threadId, commentId,
                        request.content())));
    }
}
