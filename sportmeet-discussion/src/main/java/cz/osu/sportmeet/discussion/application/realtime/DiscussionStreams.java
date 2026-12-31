package cz.osu.sportmeet.discussion.application.realtime;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.discussion.api.access.DiscussionStreamAccess;
import cz.osu.sportmeet.discussion.application.EventDiscussionAccess;
import cz.osu.sportmeet.discussion.application.exception.DiscussionAccessDeniedException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionEventNotFoundException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionGroupNotFoundException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionSignedOutException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionUserInactiveException;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NullMarked;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;

/**
 * Keeps the open discussion streams and delivers new comments to them. An open stream is not a permission: access of
 * its reader is checked again before every comment, and when the check does not pass for any reason, nothing is sent
 * and the stream ends. A reader who may still read can open a new one and load what was missed.
 * <p>
 * The streams live only in the memory of this instance of the application. Neither the text of a comment nor a login
 * is logged; the message of an exception thrown while sending is not logged either, because it may contain the text.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@Slf4j
@NullMarked
@Component
public class DiscussionStreams implements DiscussionStreamAccess
{
    private final EventDiscussionAccess eventDiscussionAccess;
    private final Executor accessExecutor;
    private final Executor writeExecutor;
    private final Map<DiscussionContext, Set<Subscription>> subscriptions = new ConcurrentHashMap<>();
    private volatile boolean shutDown;

    /**
     * Creates an empty registry.
     *
     * @param eventDiscussionAccess access policy of event discussions
     * @param accessExecutor        runs the access checks; may reject a task when overloaded
     * @param writeExecutor         runs everything that writes to a connection
     */
    public DiscussionStreams(EventDiscussionAccess eventDiscussionAccess,
                             @Qualifier("discussionStreamAccessExecutor") Executor accessExecutor,
                             @Qualifier("discussionStreamWriteExecutor") Executor writeExecutor)
    {
        this.eventDiscussionAccess =
                Preconditions.checkNotNull(eventDiscussionAccess, "eventDiscussionAccess must not be null");
        this.accessExecutor = Preconditions.checkNotNull(accessExecutor, "accessExecutor must not be null");
        this.writeExecutor = Preconditions.checkNotNull(writeExecutor, "writeExecutor must not be null");
    }

    /**
     * Opens a stream of the discussion of an event for a reader. The rules are those of reading the discussion.
     *
     * @param login    login of the signed-in user
     * @param groupId  group identifier
     * @param eventId  event identifier
     * @param signedIn tells from the current stored state whether the sign-in of the reader is still valid
     * @param stream   connection to the reader
     * @throws DiscussionUserInactiveException  if the account is not active
     * @throws DiscussionGroupNotFoundException if the group is unavailable, or private and the user is not a member
     * @throws DiscussionAccessDeniedException  if the group is public and the user is not a member
     * @throws DiscussionEventNotFoundException if the group has no such valid event
     * @throws DiscussionSignedOutException     if the sign-in ended while the stream was being opened
     * @throws IOException                      if the reader is already gone
     */
    public void openForEvent(String login, Long groupId, Long eventId, BooleanSupplier signedIn,
                             DiscussionStream stream) throws IOException
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(eventId, "eventId must not be null");
        Preconditions.checkNotNull(signedIn, "signedIn must not be null");
        Preconditions.checkNotNull(stream, "stream must not be null");

        Runnable accessCheck = () -> eventDiscussionAccess.requireReadAccess(login, groupId, eventId);
        accessCheck.run();
        open(new Subscription(new DiscussionContext(DiscussionContextType.EVENT, eventId), login, accessCheck, stream,
                new ReentrantLock()), signedIn);
    }

    /**
     * Hands a stored comment over to the streams of its event. It runs in the thread of the author after the commit,
     * so it only plans the work.
     *
     * @param created stored comment
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onCommentCreated(CommentCreated created)
    {
        Preconditions.checkNotNull(created, "created must not be null");

        long committedAt = System.nanoTime();
        DiscussionContext context = new DiscussionContext(DiscussionContextType.EVENT, created.eventId());
        Set<Subscription> readers = subscriptions.getOrDefault(context, Set.of());
        log.debug("Comment {} of event {} goes to {} open streams.", created.comment().id(), created.eventId(),
                readers.size());
        int rejected = 0;
        for (Subscription reader : readers)
        {
            try
            {
                accessExecutor.execute(() -> checkAndSend(reader, created, committedAt));
            } catch (RejectedExecutionException exception)
            {
                rejected++;
                end(reader);
            }
        }
        if (rejected > 0)
        {
            log.warn("Too many comments wait for delivery, {} streams of {} end.", rejected, context);
        }
    }

    /**
     * Keeps the connections open and forgets those whose reader is gone. No content is sent, so access is not
     * checked.
     */
    @Scheduled(fixedDelayString = "${sportmeet.discussion.stream.keep-alive:PT15S}")
    public void keepAlive()
    {
        all().forEach(subscription -> write(subscription, subscription.stream()::keepAlive));
    }

    /**
     * {@inheritDoc}
     * A stream that registers only after this call finds out by itself that the sign-in has ended.
     */
    @Override
    public void closeStreams(String login)
    {
        Preconditions.checkNotNull(login, "login must not be null");

        all().stream().filter(subscription -> subscription.login().equals(login)).forEach(this::end);
    }

    /**
     * Ends all streams as soon as the application starts to shut down. The server waits for running requests, so an
     * open stream would hold up every restart.
     */
    @EventListener(ContextClosedEvent.class)
    public void closeAll()
    {
        shutDown = true;
        all().forEach(this::end);
    }

    /**
     * Returns the number of open streams.
     *
     * @return streams open in this instance of the application
     */
    public int openStreams()
    {
        return all().size();
    }

    /**
     * Registers the stream first and only then announces it. In the opposite order, a comment stored in between would
     * be neither loaded by the reader nor delivered. The sign-in is verified in between for the same reason: it ends
     * first and the streams are closed next, so either this stream is already registered then, or the check fails.
     */
    private void open(Subscription subscription, BooleanSupplier signedIn) throws IOException
    {
        subscription.stream().onClosed(() -> forget(subscription));
        subscriptions.compute(subscription.context(), (context, readers) ->
        {
            Set<Subscription> updated = readers == null ? ConcurrentHashMap.newKeySet() : readers;
            updated.add(subscription);

            return updated;
        });
        try
        {
            if (!signedIn.getAsBoolean())
            {
                throw new DiscussionSignedOutException();
            }
            subscription.stream().ready();
        } catch (IOException | RuntimeException exception)
        {
            forget(subscription);
            throw exception;
        }
        // Checked after the registration, so that a shutdown at the same moment cannot miss this stream.
        if (shutDown)
        {
            end(subscription);
        }
        log.debug("A stream of {} opened, {} are open.", subscription.context(), openStreams());
    }

    private void checkAndSend(Subscription reader, CommentCreated created, long committedAt)
    {
        if (!isOpen(reader))
        {
            return;
        }
        try
        {
            reader.accessCheck().run();
        } catch (DiscussionUserInactiveException | DiscussionAccessDeniedException | DiscussionGroupNotFoundException
                 | DiscussionEventNotFoundException exception)
        {
            log.debug("A stream of {} ends, its reader lost access.", reader.context());
            end(reader);

            return;
        } catch (RuntimeException exception)
        {
            log.warn("A stream of {} ends, access of its reader could not be checked ({}).", reader.context(),
                    exception.getClass().getName());
            end(reader);

            return;
        }
        write(reader, () ->
        {
            reader.stream().send(created);
            log.debug("Comment {} of event {} was sent {} ms after its commit.", created.comment().id(),
                    created.eventId(), TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - committedAt));
        });
    }

    /**
     * Writes to a stream unless it has ended meanwhile. A slow reader makes the writes wait one for another, so each
     * finds out whether the stream is still open only when its turn comes.
     */
    private void write(Subscription subscription, StreamWrite write)
    {
        writeExecutor.execute(() ->
        {
            subscription.writing().lock();
            try
            {
                if (isOpen(subscription))
                {
                    write.run();
                }
            } catch (IOException exception)
            {
                log.debug("A reader of {} is gone.", subscription.context());
                forget(subscription);
            } catch (RuntimeException exception)
            {
                log.warn("A stream of {} ends, writing to it failed ({}).", subscription.context(),
                        exception.getClass().getName());
                end(subscription);
            } finally
            {
                subscription.writing().unlock();
            }
        });
    }

    /**
     * Ends a stream. It is forgotten first, so that nothing more is sent to it even if closing takes a while.
     * Whoever forgets it also closes it, so it is closed only once.
     */
    private void end(Subscription subscription)
    {
        if (!forget(subscription))
        {
            return;
        }
        writeExecutor.execute(() ->
        {
            try
            {
                subscription.stream().close();
            } catch (RuntimeException exception)
            {
                log.debug("Closing a stream of {} failed ({}).", subscription.context(),
                        exception.getClass().getName());
            }
        });
    }

    /**
     * Removes a stream from the registry.
     *
     * @return whether it was still there
     */
    private boolean forget(Subscription subscription)
    {
        AtomicBoolean removed = new AtomicBoolean();
        subscriptions.computeIfPresent(subscription.context(), (context, readers) ->
        {
            removed.set(readers.remove(subscription));

            return readers.isEmpty() ? null : readers;
        });

        return removed.get();
    }

    private boolean isOpen(Subscription subscription)
    {
        return subscriptions.getOrDefault(subscription.context(), Set.of()).contains(subscription);
    }

    private List<Subscription> all()
    {
        return subscriptions.values().stream().flatMap(Collection::stream).toList();
    }

    /**
     * One open stream with the rule its reader has to keep meeting and with the lock held while writing to it.
     */
    private record Subscription(DiscussionContext context, String login, Runnable accessCheck, DiscussionStream stream,
                                Lock writing)
    {
    }

    /**
     * One write to a stream.
     */
    @FunctionalInterface
    private interface StreamWrite
    {
        void run() throws IOException;
    }
}
