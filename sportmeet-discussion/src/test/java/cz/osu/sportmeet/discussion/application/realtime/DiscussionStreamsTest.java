package cz.osu.sportmeet.discussion.application.realtime;

import cz.osu.sportmeet.discussion.application.EventDiscussionAccess;
import cz.osu.sportmeet.discussion.application.dto.CommentView;
import cz.osu.sportmeet.discussion.application.exception.DiscussionAccessDeniedException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionEventNotFoundException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionGroupNotFoundException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionSignedOutException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionUserInactiveException;
import cz.osu.sportmeet.event.api.access.EventSummary;
import cz.osu.sportmeet.user.api.lookup.UserSummary;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests who receives a new comment and what ends an open stream. Everything runs in the calling thread, unless a test
 * holds the work back itself.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@ExtendWith(OutputCaptureExtension.class)
class DiscussionStreamsTest
{
    private static final long GROUP_ID = 2L;
    private static final long EVENT_ID = 3L;
    private static final long OTHER_EVENT_ID = 4L;
    private static final String SECRET = "Secret text of the comment";
    private static final Executor DIRECT = Runnable::run;
    private static final BooleanSupplier SIGNED_IN = () -> true;

    private final EventDiscussionAccess access = mock(EventDiscussionAccess.class);
    private final DiscussionStreams streams = new DiscussionStreams(access, DIRECT, DIRECT);

    @BeforeEach
    void allowEveryone()
    {
        when(access.requireReadAccess(any(), any(), any())).thenReturn(new EventSummary(EVENT_ID, "Training"));
    }

    /**
     * A client loads the discussion after {@code ready}. If the stream were registered later, a comment stored in
     * between would be in neither of them.
     */
    @Test
    void registersBeforeAnnouncingReady() throws IOException
    {
        DiscussionStream stream = mock(DiscussionStream.class);
        List<Integer> openWhenReady = new ArrayList<>();
        doAnswer(call -> openWhenReady.add(streams.openStreams())).when(stream).ready();

        streams.openForEvent("reader", GROUP_ID, EVENT_ID, SIGNED_IN, stream);

        assertThat(openWhenReady).containsExactly(1);
    }

    @Test
    void refusedReaderIsNotRegistered()
    {
        DiscussionStream stream = mock(DiscussionStream.class);
        DiscussionAccessDeniedException denied = DiscussionAccessDeniedException.forReading();
        when(access.requireReadAccess("stranger", GROUP_ID, EVENT_ID)).thenThrow(denied);

        assertThatThrownBy(() -> streams.openForEvent("stranger", GROUP_ID, EVENT_ID, SIGNED_IN, stream)).isSameAs(denied);

        assertThat(streams.openStreams()).isZero();
        verifyNoInteractions(stream);
    }

    /**
     * Verified any earlier, a logout right after the check would be noticed neither by it nor by closing the streams.
     */
    @Test
    void signInIsVerifiedOnlyAfterTheRegistration()
    {
        DiscussionStream stream = mock(DiscussionStream.class);
        List<Integer> openWhenVerified = new ArrayList<>();

        assertThatThrownBy(() -> streams.openForEvent("reader", GROUP_ID, EVENT_ID, () ->
        {
            openWhenVerified.add(streams.openStreams());

            return false;
        }, stream)).isInstanceOf(DiscussionSignedOutException.class);

        assertThat(openWhenVerified).containsExactly(1);
        assertThat(streams.openStreams()).isZero();
        verify(stream).onClosed(any());
        verifyNoMoreInteractions(stream);
    }

    @Test
    void streamThatCannotBeAnnouncedIsNotKept() throws IOException
    {
        DiscussionStream stream = mock(DiscussionStream.class);
        IOException failure = new IOException("Simulated failure");
        doThrow(failure).when(stream).ready();

        assertThatThrownBy(() -> streams.openForEvent("reader", GROUP_ID, EVENT_ID, SIGNED_IN, stream)).isSameAs(failure);

        assertThat(streams.openStreams()).isZero();
    }

    @Test
    void deliversOnlyToStreamsOfTheSameEvent() throws IOException
    {
        DiscussionStream first = open("reader", EVENT_ID);
        DiscussionStream second = open("author", EVENT_ID);
        DiscussionStream other = open("reader", OTHER_EVENT_ID);
        CommentCreated created = created(EVENT_ID);
        CommentCreated createdElsewhere = created(OTHER_EVENT_ID);

        streams.onCommentCreated(created);
        streams.onCommentCreated(createdElsewhere);

        verify(first).send(created);
        verify(second).send(created);
        verify(other).send(createdElsewhere);
        verify(first, never()).send(createdElsewhere);
        verify(other, never()).send(created);
    }

    @Test
    void checksAccessAgainBeforeEverySend() throws IOException
    {
        DiscussionStream stream = open("reader", EVENT_ID);

        streams.onCommentCreated(created(EVENT_ID));
        streams.onCommentCreated(created(EVENT_ID));
        streams.onCommentCreated(created(EVENT_ID));

        verify(stream, times(3)).send(any());
        // Once for opening and once for each of the three comments.
        verify(access, times(4)).requireReadAccess("reader", GROUP_ID, EVENT_ID);
    }

    @ParameterizedTest
    @MethodSource("failuresOfTheAccessCheck")
    void lostAccessEndsTheStreamWithoutSending(RuntimeException failure) throws IOException
    {
        DiscussionStream removed = open("removed", EVENT_ID);
        DiscussionStream member = open("member", EVENT_ID);
        when(access.requireReadAccess("removed", GROUP_ID, EVENT_ID)).thenThrow(failure);

        streams.onCommentCreated(created(EVENT_ID));

        verify(removed, never()).send(any());
        verify(removed).close();
        verify(member).send(any());
        assertThat(streams.openStreams()).isEqualTo(1);
    }

    static Stream<RuntimeException> failuresOfTheAccessCheck()
    {
        return Stream.of(new DiscussionUserInactiveException(), DiscussionAccessDeniedException.forReading(),
                new DiscussionGroupNotFoundException(), new DiscussionEventNotFoundException(),
                new DataAccessResourceFailureException("Simulated outage of the database"));
    }

    /**
     * The check may take a while. A stream ended meanwhile, for example by a logout, must not get the comment.
     */
    @Test
    void streamEndedDuringTheCheckReceivesNothing() throws IOException
    {
        List<Runnable> waiting = new ArrayList<>();
        DiscussionStreams held = new DiscussionStreams(access, DIRECT, waiting::add);
        DiscussionStream stream = mock(DiscussionStream.class);
        held.openForEvent("reader", GROUP_ID, EVENT_ID, SIGNED_IN, stream);

        held.onCommentCreated(created(EVENT_ID));
        held.closeStreams("reader");
        waiting.forEach(Runnable::run);

        verify(stream, never()).send(any());
        verify(stream).close();
    }

    @Test
    void oneFailingStreamDoesNotStopTheOthers(CapturedOutput output) throws IOException
    {
        DiscussionStream disconnected = open("disconnected", EVENT_ID);
        DiscussionStream broken = open("broken", EVENT_ID);
        DiscussionStream healthy = open("healthy", EVENT_ID);
        doThrow(new IOException("Broken pipe")).when(disconnected).send(any());
        // Spring puts the data being sent into the message of the exception.
        doThrow(new IllegalStateException("Failed to send " + SECRET)).when(broken).send(any());

        streams.onCommentCreated(created(EVENT_ID));

        verify(healthy).send(any());
        verify(broken).close();
        // The container finishes a connection whose client is gone.
        verify(disconnected, never()).close();
        assertThat(streams.openStreams()).isEqualTo(1);
        assertThat(output).doesNotContain(SECRET);
    }

    /**
     * A logout and a failed write may end the same stream at once. Closing it again would touch a response that the
     * server may already be reusing.
     */
    @Test
    void streamIsClosedOnlyOnce() throws IOException
    {
        DiscussionStream stream = open("reader", EVENT_ID);
        doAnswer(call ->
        {
            streams.closeStreams("reader");
            throw new IllegalStateException("Simulated write to a closed stream");
        }).when(stream).send(any());

        streams.onCommentCreated(created(EVENT_ID));

        verify(stream).close();
    }

    /**
     * Writes to a reader who receives slowly wait one for another. Those still waiting when the stream ends must be
     * dropped, however long ago they were planned.
     */
    @Test
    @Timeout(20)
    void commentsWaitingForASlowReaderAreDroppedWhenTheStreamEnds() throws Exception
    {
        List<Thread> writers = new CopyOnWriteArrayList<>();
        DiscussionStreams concurrent = new DiscussionStreams(access, DIRECT,
                task -> writers.add(Thread.startVirtualThread(task)));
        DiscussionStream stream = mock(DiscussionStream.class);
        concurrent.openForEvent("reader", GROUP_ID, EVENT_ID, SIGNED_IN, stream);
        CountDownLatch reading = new CountDownLatch(1);
        AtomicInteger sent = new AtomicInteger();
        doAnswer(call ->
        {
            sent.incrementAndGet();
            reading.await();

            return null;
        }).when(stream).send(any());

        concurrent.onCommentCreated(created(EVENT_ID));
        await().until(() -> sent.get() == 1);
        concurrent.onCommentCreated(created(EVENT_ID));
        await().until(() -> writers.size() == 2 && writers.getLast().getState() == Thread.State.WAITING);
        concurrent.closeStreams("reader");
        reading.countDown();
        for (Thread writer : writers)
        {
            writer.join();
        }

        assertThat(sent).hasValue(1);
        verify(stream).close();
    }

    @Test
    void failedClosingStopsNobody() throws IOException
    {
        DiscussionStream failing = open("leaving", EVENT_ID);
        DiscussionStream other = open("leaving", OTHER_EVENT_ID);
        doThrow(new IllegalStateException("Simulated failure")).when(failing).close();
        doThrow(new IllegalStateException("Simulated failure")).when(other).close();

        assertThatCode(() -> streams.closeStreams("leaving")).doesNotThrowAnyException();

        verify(failing).close();
        verify(other).close();
    }

    /**
     * The comment is already stored and its author must get the answer, so an overload may only end the streams.
     */
    @Test
    void overloadEndsTheStreams(CapturedOutput output) throws IOException
    {
        DiscussionStreams overloaded = new DiscussionStreams(access, task ->
        {
            throw new RejectedExecutionException("Simulated full queue");
        }, DIRECT);
        DiscussionStream stream = mock(DiscussionStream.class);
        DiscussionStream another = mock(DiscussionStream.class);
        overloaded.openForEvent("reader", GROUP_ID, EVENT_ID, SIGNED_IN, stream);
        overloaded.openForEvent("member", GROUP_ID, EVENT_ID, SIGNED_IN, another);

        assertThatCode(() -> overloaded.onCommentCreated(created(EVENT_ID))).doesNotThrowAnyException();

        verify(stream, never()).send(any());
        verify(stream).close();
        verify(another).close();
        assertThat(overloaded.openStreams()).isZero();
        assertThat(output.getAll().lines().filter(line -> line.contains("Too many comments"))).hasSize(1);
    }

    @Test
    void closesStreamsOfOneUserOnly() throws IOException
    {
        DiscussionStream first = open("leaving", EVENT_ID);
        DiscussionStream second = open("leaving", OTHER_EVENT_ID);
        DiscussionStream staying = open("staying", EVENT_ID);

        streams.closeStreams("leaving");

        verify(first).close();
        verify(second).close();
        verify(staying, never()).close();
        assertThat(streams.openStreams()).isEqualTo(1);
    }

    @Test
    void closedStreamIsForgotten() throws IOException
    {
        DiscussionStream stream = open("reader", EVENT_ID);
        ArgumentCaptor<Runnable> onClosed = ArgumentCaptor.forClass(Runnable.class);
        verify(stream).onClosed(onClosed.capture());

        onClosed.getValue().run();
        streams.onCommentCreated(created(EVENT_ID));

        assertThat(streams.openStreams()).isZero();
        verify(stream, never()).send(any());
    }

    @Test
    void keepAliveReachesEveryStreamAndForgetsTheDeadOnes() throws IOException
    {
        DiscussionStream alive = open("alive", EVENT_ID);
        DiscussionStream dead = open("dead", OTHER_EVENT_ID);
        doThrow(new IOException("Broken pipe")).when(dead).keepAlive();

        streams.keepAlive();

        verify(alive).keepAlive();
        assertThat(streams.openStreams()).isEqualTo(1);
    }

    @Test
    void nothingStaysOpenAfterShutdown() throws IOException
    {
        DiscussionStream before = open("reader", EVENT_ID);

        streams.closeAll();
        DiscussionStream after = open("reader", EVENT_ID);

        verify(before).close();
        verify(after).close();
        assertThat(streams.openStreams()).isZero();
    }

    private DiscussionStream open(String login, long eventId) throws IOException
    {
        DiscussionStream stream = mock(DiscussionStream.class);
        streams.openForEvent(login, GROUP_ID, eventId, SIGNED_IN, stream);

        return stream;
    }

    private static CommentCreated created(long eventId)
    {
        return new CommentCreated(eventId, eventId + 100, new CommentView(41L, 5L, null, SECRET,
                new UserSummary(8L, "Petr"), OffsetDateTime.parse("2026-12-30T17:05:00Z"), 0));
    }
}
