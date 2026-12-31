package cz.osu.sportmeet.discussion.application;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.common.application.InvalidInputException;
import cz.osu.sportmeet.common.application.PageResult;
import cz.osu.sportmeet.discussion.application.dto.CommentPage;
import cz.osu.sportmeet.discussion.application.dto.CommentView;
import cz.osu.sportmeet.discussion.application.dto.EventDiscussion;
import cz.osu.sportmeet.discussion.application.dto.EventWriteAccess;
import cz.osu.sportmeet.discussion.application.dto.GroupDiscussion;
import cz.osu.sportmeet.discussion.application.dto.ThreadSummary;
import cz.osu.sportmeet.discussion.application.exception.DiscussionCommentNotFoundException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionNotFoundException;
import cz.osu.sportmeet.discussion.application.exception.DiscussionThreadNotFoundException;
import cz.osu.sportmeet.discussion.application.realtime.CommentCreated;
import cz.osu.sportmeet.discussion.persistence.entity.Discussion;
import cz.osu.sportmeet.discussion.persistence.entity.DiscussionComment;
import cz.osu.sportmeet.discussion.persistence.entity.DiscussionThread;
import cz.osu.sportmeet.discussion.persistence.repository.DiscussionCommentRepository;
import cz.osu.sportmeet.discussion.persistence.repository.DiscussionRepository;
import cz.osu.sportmeet.discussion.persistence.repository.DiscussionThreadRepository;
import cz.osu.sportmeet.discussion.persistence.repository.ReplyCount;
import cz.osu.sportmeet.event.api.access.EventSummary;
import cz.osu.sportmeet.user.api.lookup.UserLookupFacade;
import cz.osu.sportmeet.user.api.lookup.UserSummary;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Implements discussion use cases provided by {@link DiscussionFacade}.
 * Every use case checks access through {@link EventDiscussionAccess} or {@link GroupDiscussionAccess} before reading
 * or writing any discussion data.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@Slf4j
@NullMarked
@Service
public class DiscussionFacadeImpl implements DiscussionFacade
{
    private static final int MAX_PAGE_SIZE = 100;

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("dataInfo.created"), Sort.Order.desc("id"));

    private final EventDiscussionAccess eventDiscussionAccess;
    private final GroupDiscussionAccess groupDiscussionAccess;
    private final DiscussionRepository discussionRepository;
    private final DiscussionThreadRepository threadRepository;
    private final DiscussionCommentRepository commentRepository;
    private final UserLookupFacade userLookupFacade;
    private final ApplicationEventPublisher events;

    /**
     * Creates the facade.
     *
     * @param eventDiscussionAccess access policy of event discussions
     * @param groupDiscussionAccess access policy of group discussions
     * @param discussionRepository  discussion persistence
     * @param threadRepository      thread persistence
     * @param commentRepository     comment persistence
     * @param userLookupFacade      identification of authors
     * @param events                publisher of stored comments for the open discussions
     */
    public DiscussionFacadeImpl(EventDiscussionAccess eventDiscussionAccess,
                                GroupDiscussionAccess groupDiscussionAccess,
                                DiscussionRepository discussionRepository,
                                DiscussionThreadRepository threadRepository,
                                DiscussionCommentRepository commentRepository,
                                UserLookupFacade userLookupFacade,
                                ApplicationEventPublisher events)
    {
        this.eventDiscussionAccess =
                Preconditions.checkNotNull(eventDiscussionAccess, "eventDiscussionAccess must not be null");
        this.groupDiscussionAccess =
                Preconditions.checkNotNull(groupDiscussionAccess, "groupDiscussionAccess must not be null");
        this.discussionRepository =
                Preconditions.checkNotNull(discussionRepository, "discussionRepository must not be null");
        this.threadRepository = Preconditions.checkNotNull(threadRepository, "threadRepository must not be null");
        this.commentRepository = Preconditions.checkNotNull(commentRepository, "commentRepository must not be null");
        this.userLookupFacade = Preconditions.checkNotNull(userLookupFacade, "userLookupFacade must not be null");
        this.events = Preconditions.checkNotNull(events, "events must not be null");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public EventDiscussion getEventDiscussion(String login, Long groupId, Long eventId, int page, int size)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(eventId, "eventId must not be null");

        // Paging is the shape of the request, so it is validated before any access check.
        checkThreadPaging(page, size);

        EventSummary event = eventDiscussionAccess.requireReadAccess(login, groupId, eventId);
        Long discussionId = findEventDiscussion(event.id()).map(Discussion::getId).orElse(null);

        return new EventDiscussion(event.id(), event.title(), discussionId, threadPage(discussionId, page, size));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public CommentPage listComments(String login, Long groupId, Long eventId, Long threadId, @Nullable Long parentId,
                                    @Nullable String cursor, int size)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(eventId, "eventId must not be null");
        Preconditions.checkNotNull(threadId, "threadId must not be null");

        // Size and cursor are the shape of the request, so they are validated before any access check.
        checkPageSize(size);
        CommentCursor position = CommentCursor.decode(cursor);

        EventSummary event = eventDiscussionAccess.requireReadAccess(login, groupId, eventId);
        requireEventThread(event.id(), threadId);

        return commentPage(threadId, parentId, position, size);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public GroupDiscussion getGroupDiscussion(String login, Long groupId, int page, int size)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");

        // Paging is the shape of the request, so it is validated before any access check.
        checkThreadPaging(page, size);

        groupDiscussionAccess.requireReadAccess(login, groupId);
        Long discussionId = findGroupDiscussion(groupId).map(Discussion::getId).orElse(null);

        return new GroupDiscussion(groupId, discussionId, threadPage(discussionId, page, size));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(readOnly = true)
    public CommentPage listGroupComments(String login, Long groupId, Long threadId, @Nullable Long parentId,
                                         @Nullable String cursor, int size)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(threadId, "threadId must not be null");

        // Size and cursor are the shape of the request, so they are validated before any access check.
        checkPageSize(size);
        CommentCursor position = CommentCursor.decode(cursor);

        groupDiscussionAccess.requireReadAccess(login, groupId);
        requireGroupThread(groupId, threadId);

        return commentPage(threadId, parentId, position, size);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ThreadSummary createThread(String login, Long groupId, Long eventId, @Nullable String title)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(eventId, "eventId must not be null");

        // Access comes first, so that a non-member gets the same answer whatever title they send.
        EventWriteAccess access = eventDiscussionAccess.requireWriteAccess(login, groupId, eventId);
        String normalizedTitle = ThreadTitle.normalize(title);
        Long discussionId = findEventDiscussion(access.event().id())
                .map(Discussion::getId)
                .orElseThrow(DiscussionNotFoundException::new);

        return storeThread(discussionId, access.userId(), normalizedTitle);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public ThreadSummary createGroupThread(String login, Long groupId, @Nullable String title)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");

        // Access comes first, so that a non-member gets the same answer whatever title they send.
        Long authorId = groupDiscussionAccess.requireWriteAccess(login, groupId);
        String normalizedTitle = ThreadTitle.normalize(title);
        Long discussionId = findGroupDiscussion(groupId)
                .map(Discussion::getId)
                .orElseThrow(DiscussionNotFoundException::new);

        return storeThread(discussionId, authorId, normalizedTitle);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public CommentView createComment(String login, Long groupId, Long eventId, Long threadId,
                                     @Nullable String content)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(eventId, "eventId must not be null");
        Preconditions.checkNotNull(threadId, "threadId must not be null");

        // Access comes first, so that a non-member gets the same answer whatever text they send.
        EventWriteAccess access = eventDiscussionAccess.requireWriteAccess(login, groupId, eventId);
        String normalizedContent = CommentContent.normalize(content);
        Long discussionId = requireEventThread(access.event().id(), threadId);
        CommentView comment = storeComment(threadId, access.userId(), normalizedContent);

        return announced(access.event().id(), discussionId, comment);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public CommentView createReply(String login, Long groupId, Long eventId, Long threadId, Long parentId,
                                   @Nullable String content)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(eventId, "eventId must not be null");
        Preconditions.checkNotNull(threadId, "threadId must not be null");
        Preconditions.checkNotNull(parentId, "parentId must not be null");

        // Access comes first, so that a non-member gets the same answer whatever text they send.
        EventWriteAccess access = eventDiscussionAccess.requireWriteAccess(login, groupId, eventId);
        String normalizedContent = CommentContent.normalize(content);
        Long discussionId = requireEventThread(access.event().id(), threadId);
        CommentView reply = storeReply(threadId, parentId, access.userId(), normalizedContent);

        return announced(access.event().id(), discussionId, reply);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public CommentView createGroupComment(String login, Long groupId, Long threadId, @Nullable String content)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(threadId, "threadId must not be null");

        // Access comes first, so that a non-member gets the same answer whatever text they send.
        Long authorId = groupDiscussionAccess.requireWriteAccess(login, groupId);
        String normalizedContent = CommentContent.normalize(content);
        requireGroupThread(groupId, threadId);

        return storeComment(threadId, authorId, normalizedContent);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public CommentView createGroupReply(String login, Long groupId, Long threadId, Long parentId,
                                        @Nullable String content)
    {
        Preconditions.checkNotNull(login, "login must not be null");
        Preconditions.checkNotNull(groupId, "groupId must not be null");
        Preconditions.checkNotNull(threadId, "threadId must not be null");
        Preconditions.checkNotNull(parentId, "parentId must not be null");

        // Access comes first, so that a non-member gets the same answer whatever text they send.
        Long authorId = groupDiscussionAccess.requireWriteAccess(login, groupId);
        String normalizedContent = CommentContent.normalize(content);
        requireGroupThread(groupId, threadId);

        return storeReply(threadId, parentId, authorId, normalizedContent);
    }

    private static void checkThreadPaging(int page, int size)
    {
        InvalidInputException.check(page >= 0, "Page must not be negative.");
        checkPageSize(size);
        // Spring Data computes the offset as page * size and fails for an offset above Integer.MAX_VALUE.
        InvalidInputException.check(page <= Integer.MAX_VALUE / size, "Page is too large.");
    }

    private static void checkPageSize(int size)
    {
        InvalidInputException.check(size >= 1 && size <= MAX_PAGE_SIZE, "Page size must be between 1 and 100.");
    }

    /**
     * Returns one page of the valid threads of a discussion, newest first. The caller has already checked the right to
     * read the discussion.
     *
     * @param discussionId discussion, or null when its owner has none, which gives an empty page
     */
    private PageResult<ThreadSummary> threadPage(@Nullable Long discussionId, int page, int size)
    {
        if (discussionId == null)
        {
            return new PageResult<>(List.of(), page, size, 0, 0);
        }

        Page<DiscussionThread> result = threadRepository.findByDiscussionIdAndValidTrue(discussionId,
                PageRequest.of(page, size, NEWEST_FIRST));
        Map<Long, UserSummary> authors =
                authors(result.getContent().stream().map(DiscussionThread::getAuthorId).toList());
        List<ThreadSummary> content = result.getContent().stream()
                .map(thread -> summary(thread, authors))
                .toList();

        return new PageResult<>(content, result.getNumber(), result.getSize(), result.getTotalElements(),
                result.getTotalPages());
    }

    /**
     * Returns one page of one level of the comment tree of a thread, newest first. The caller has already checked the
     * right to read the discussion and that the thread belongs to it. The parent is looked up within the thread, so an
     * identifier from elsewhere cannot open foreign content.
     */
    private CommentPage commentPage(Long threadId, @Nullable Long parentId, CommentCursor position, int size)
    {
        if (parentId != null && !commentRepository.existsByIdAndThreadIdAndValidTrue(parentId, threadId))
        {
            throw new DiscussionCommentNotFoundException();
        }

        // One row above the page size only tells whether an older page exists.
        Limit limit = Limit.of(size + 1);
        List<DiscussionComment> found = parentId == null
                ? commentRepository.findRootsBefore(threadId, position.createdAt(), position.commentId(), limit)
                : commentRepository.findRepliesBefore(threadId, parentId, position.createdAt(), position.commentId(),
                        limit);
        if (found.isEmpty())
        {
            return new CommentPage(List.of(), null);
        }

        boolean hasMore = found.size() > size;
        List<DiscussionComment> comments = hasMore ? found.subList(0, size) : found;
        Map<Long, Long> replyCounts = commentRepository
                .countValidReplies(comments.stream().map(DiscussionComment::getId).toList())
                .stream()
                .collect(Collectors.toMap(ReplyCount::parentId, ReplyCount::count));
        Map<Long, UserSummary> authors = authors(comments.stream().map(DiscussionComment::getAuthorId).toList());
        List<CommentView> content = comments.stream()
                .map(comment -> view(comment, authors, replyCounts.getOrDefault(comment.getId(), 0L)))
                .toList();

        DiscussionComment last = comments.getLast();
        String nextCursor = hasMore
                ? new CommentCursor(last.getDataInfo().getCreated(), last.getId()).encode()
                : null;

        return new CommentPage(content, nextCursor);
    }

    /**
     * Returns the current time as the database keeps it, in microseconds. A finer time in the response would differ
     * from the one in the list.
     */
    private static OffsetDateTime now()
    {
        return OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
    }

    /**
     * Stores a new thread. The caller has already checked the right of the author to contribute to the discussion.
     */
    private ThreadSummary storeThread(Long discussionId, Long authorId, String title)
    {
        DiscussionThread thread =
                threadRepository.save(DiscussionThread.create(discussionId, authorId, title, now()));

        return summary(thread, authors(List.of(authorId)));
    }

    /**
     * Stores a new top-level comment. The caller has already checked the right of the author to contribute and that
     * the thread belongs to the discussion.
     */
    private CommentView storeComment(Long threadId, Long authorId, String content)
    {
        DiscussionComment comment =
                commentRepository.save(DiscussionComment.createTopLevel(threadId, authorId, content, now()));

        return view(comment, authors(List.of(authorId)), 0);
    }

    /**
     * Stores a new reply under the same conditions as {@link #storeComment}. The parent has to be a valid comment of
     * the thread and stays locked until the end of the transaction. Without it nothing is stored, so a reply never
     * turns into a top-level comment.
     */
    private CommentView storeReply(Long threadId, Long parentId, Long authorId, String content)
    {
        DiscussionComment parent = commentRepository.findValidForReply(parentId, threadId)
                .orElseThrow(DiscussionCommentNotFoundException::new);
        DiscussionComment reply =
                commentRepository.save(DiscussionComment.createReply(parent, authorId, content, now()));

        return view(reply, authors(List.of(authorId)), 0);
    }

    /**
     * Requires a valid thread of the discussion of the event.
     *
     * @return identifier of that discussion
     */
    private Long requireEventThread(Long eventId, Long threadId)
    {
        Long discussionId = findEventDiscussion(eventId)
                .map(Discussion::getId)
                .orElseThrow(DiscussionThreadNotFoundException::new);
        requireThread(discussionId, threadId);

        return discussionId;
    }

    /**
     * Requires a valid thread of the discussion of the group.
     *
     * @return identifier of that discussion
     */
    private Long requireGroupThread(Long groupId, Long threadId)
    {
        Long discussionId = findGroupDiscussion(groupId)
                .map(Discussion::getId)
                .orElseThrow(DiscussionThreadNotFoundException::new);
        requireThread(discussionId, threadId);

        return discussionId;
    }

    /**
     * Requires a valid thread of the given discussion. The thread is always looked up within it, so an identifier from
     * elsewhere gives no access to foreign content.
     */
    private void requireThread(Long discussionId, Long threadId)
    {
        threadRepository.findByIdAndDiscussionIdAndValidTrue(threadId, discussionId)
                .orElseThrow(DiscussionThreadNotFoundException::new);
    }

    /**
     * Announces a stored comment to the open discussions. It is the last step of the use case, so whatever fails
     * before it leaves nothing to announce; a later rollback is recognized by the listener.
     */
    private CommentView announced(Long eventId, Long discussionId, CommentView comment)
    {
        events.publishEvent(new CommentCreated(eventId, discussionId, comment));

        return comment;
    }

    private Optional<Discussion> findEventDiscussion(Long eventId)
    {
        return single(discussionRepository.findByEventIdAndGroupIdIsNullAndValidTrue(eventId), "Event", eventId);
    }

    private Optional<Discussion> findGroupDiscussion(Long groupId)
    {
        return single(discussionRepository.findByGroupIdAndEventIdIsNullAndValidTrue(groupId), "Group", groupId);
    }

    /**
     * Returns the only valid discussion of its owner. Several of them are inconsistent data: none is chosen.
     */
    private static Optional<Discussion> single(List<Discussion> discussions, String owner, Long ownerId)
    {
        if (discussions.size() > 1)
        {
            log.error("{} {} has more than one valid discussion.", owner, ownerId);
            throw new IllegalStateException(owner + " " + ownerId + " has more than one valid discussion");
        }

        return discussions.stream().findFirst();
    }

    /**
     * Loads the given authors in one query.
     */
    private Map<Long, UserSummary> authors(Collection<Long> authorIds)
    {
        return userLookupFacade.findUserSummaries(Set.copyOf(authorIds)).stream()
                .collect(Collectors.toMap(UserSummary::id, Function.identity()));
    }

    private static ThreadSummary summary(DiscussionThread thread, Map<Long, UserSummary> authors)
    {
        return new ThreadSummary(thread.getId(), thread.getTitle(), author(authors, thread.getAuthorId()),
                thread.getDataInfo().getCreated());
    }

    private static CommentView view(DiscussionComment comment, Map<Long, UserSummary> authors, long replyCount)
    {
        return new CommentView(comment.getId(), comment.getThreadId(), comment.getParentId(), comment.getContent(),
                author(authors, comment.getAuthorId()), comment.getDataInfo().getCreated(), replyCount);
    }

    private static UserSummary author(Map<Long, UserSummary> authors, Long authorId)
    {
        UserSummary author = authors.get(authorId);
        // A foreign key guarantees the user exists; a missing one means inconsistent data, not a client error.
        Preconditions.checkState(author != null, "Author user %s does not exist", authorId);

        return author;
    }
}
