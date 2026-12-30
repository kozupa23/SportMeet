package cz.osu.sportmeet.discussion.application.realtime;

import org.jspecify.annotations.NullMarked;

import java.io.IOException;

/**
 * One open connection to a reader of a discussion, implemented by the transport. Its methods may be called from
 * several threads at once.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public interface DiscussionStream
{
    /**
     * Tells the reader that from now on new comments arrive, so it can load the current state.
     *
     * @throws IOException if the reader is gone
     */
    void ready() throws IOException;

    /**
     * Sends a new comment. The caller has just checked that the reader may see it.
     *
     * @param created stored comment
     * @throws IOException if the reader is gone
     */
    void send(CommentCreated created) throws IOException;

    /**
     * Sends a message without content, which keeps the connection open and reveals a reader that is gone.
     *
     * @throws IOException if the reader is gone
     */
    void keepAlive() throws IOException;

    /**
     * Ends the connection. It must not be called after an {@link IOException}, such a connection is finished by
     * the container.
     */
    void close();

    /**
     * Registers what happens when the connection ends for any reason.
     *
     * @param callback action to run
     */
    void onClosed(Runnable callback);
}
