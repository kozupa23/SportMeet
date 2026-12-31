package cz.osu.sportmeet.discussion.api;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.discussion.api.dto.DiscussionStreamMessage;
import cz.osu.sportmeet.discussion.application.realtime.CommentCreated;
import cz.osu.sportmeet.discussion.application.realtime.DiscussionStream;
import org.jspecify.annotations.NullMarked;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;

/**
 * Discussion stream sent as Server-Sent Events. The emitter itself takes care of calls from several threads.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
final class SseDiscussionStream implements DiscussionStream
{
    private final SseEmitter emitter;

    /**
     * Wraps the emitter of one response.
     *
     * @param emitter emitter that has not been used yet
     */
    SseDiscussionStream(SseEmitter emitter)
    {
        this.emitter = Preconditions.checkNotNull(emitter, "emitter must not be null");
        // Without it, Spring treats the end of the lifetime as a request that failed to answer in time.
        emitter.onTimeout(emitter::complete);
    }

    @Override
    public void ready() throws IOException
    {
        // A browser does not report an event without data.
        emitter.send(SseEmitter.event().name("ready").data("{}"));
    }

    @Override
    public void send(CommentCreated created) throws IOException
    {
        DiscussionStreamMessage message = DiscussionApiMapper.toMessage(created);
        emitter.send(SseEmitter.event().name(message.type()).data(message, MediaType.APPLICATION_JSON));
    }

    @Override
    public void keepAlive() throws IOException
    {
        emitter.send(SseEmitter.event().comment("keep-alive"));
    }

    @Override
    public void close()
    {
        emitter.complete();
    }

    @Override
    public void onClosed(Runnable callback)
    {
        emitter.onCompletion(callback);
    }
}
