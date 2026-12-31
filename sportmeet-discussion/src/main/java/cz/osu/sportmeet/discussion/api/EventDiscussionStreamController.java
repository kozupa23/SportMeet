package cz.osu.sportmeet.discussion.api;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.discussion.api.access.DiscussionStreamAuthentication;
import cz.osu.sportmeet.discussion.application.realtime.DiscussionStreams;
import jakarta.servlet.http.HttpSession;
import org.jspecify.annotations.NullMarked;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.security.Principal;
import java.time.Duration;

/**
 * Exposes receiving new comments of an event discussion without asking for them repeatedly.
 * The acting user is always taken from the authenticated session, never from the request.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@RestController
@RequestMapping("/api/v1/groups/{groupId}/events/{eventId}/discussion/stream")
public final class EventDiscussionStreamController
{
    private final DiscussionStreams streams;
    private final DiscussionStreamAuthentication authentication;
    private final Duration lifetime;

    /**
     * Initializes the controller.
     *
     * @param streams        registry of open streams
     * @param authentication verification that a sign-in has not ended meanwhile
     * @param lifetime       longest time a stream stays open; the browser then connects again and is authenticated anew
     */
    public EventDiscussionStreamController(DiscussionStreams streams, DiscussionStreamAuthentication authentication,
                                           @Value("${sportmeet.discussion.stream.timeout:PT10M}") Duration lifetime)
    {
        this.streams = Preconditions.checkNotNull(streams, "streams must not be null");
        this.authentication = Preconditions.checkNotNull(authentication, "authentication must not be null");
        this.lifetime = Preconditions.checkNotNull(lifetime, "lifetime must not be null");
        // The server understands zero as no limit at all.
        Preconditions.checkArgument(lifetime.toMillis() > 0, "lifetime must be positive");
    }

    /**
     * Opens a stream of new comments and replies in the discussion of an event.
     *
     * @param groupId   organizing group
     * @param eventId   event identifier
     * @param principal signed-in user
     * @param session   session of the user
     * @return HTTP 200 response that stays open and carries the events
     * @throws IOException if the client is already gone
     */
    @GetMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter openStream(@PathVariable Long groupId, @PathVariable Long eventId, Principal principal,
                                 HttpSession session) throws IOException
    {
        String sessionId = session.getId();
        SseEmitter emitter = new SseEmitter(lifetime.toMillis());
        streams.openForEvent(principal.getName(), groupId, eventId,
                () -> authentication.isStillValid(principal, sessionId), new SseDiscussionStream(emitter));

        return emitter;
    }

    /**
     * Refuses {@code HEAD}, which Spring would otherwise answer by opening a stream without a body. Nothing would be
     * written to its connection, so a client that left would not be noticed until the end of the lifetime.
     *
     * @return HTTP 405 response
     */
    @RequestMapping(method = RequestMethod.HEAD)
    public ResponseEntity<Void> refuseHead()
    {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).allow(HttpMethod.GET).build();
    }
}
