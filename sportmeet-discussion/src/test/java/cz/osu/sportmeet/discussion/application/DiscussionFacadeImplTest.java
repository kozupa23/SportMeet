package cz.osu.sportmeet.discussion.application;

import cz.osu.sportmeet.common.application.InvalidInputException;
import cz.osu.sportmeet.common.persistence.DataInfo;
import cz.osu.sportmeet.discussion.application.dto.EventDiscussion;
import cz.osu.sportmeet.discussion.application.dto.CommentPage;
import cz.osu.sportmeet.discussion.application.dto.CommentView;
import cz.osu.sportmeet.discussion.application.dto.EventWriteAccess;
import cz.osu.sportmeet.discussion.application.dto.GroupDiscussion;
import cz.osu.sportmeet.discussion.application.dto.ThreadSummary;
import cz.osu.sportmeet.discussion.application.exception.DiscussionAccessDeniedException;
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
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests the discussion use cases: reading the discussion of an event or a group and its comments, founding a thread in
 * it, adding a comment or a reply and announcing them.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
class DiscussionFacadeImplTest
{
    private static final String LOGIN = "reader";
    private static final long GROUP_ID = 2L;
    private static final long EVENT_ID = 3L;
    private static final long THREAD_ID = 4L;
    private static final OffsetDateTime CREATED = OffsetDateTime.parse("2026-12-20T17:05:00Z");

    private final EventDiscussionAccess access = mock(EventDiscussionAccess.class);
    private final GroupDiscussionAccess groupAccess = mock(GroupDiscussionAccess.class);
    private final DiscussionRepository discussions = mock(DiscussionRepository.class);
    private final DiscussionThreadRepository threads = mock(DiscussionThreadRepository.class);
    private final DiscussionCommentRepository comments = mock(DiscussionCommentRepository.class);
    private final UserLookupFacade users = mock(UserLookupFacade.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final DiscussionFacade facade =
            new DiscussionFacadeImpl(access, groupAccess, discussions, threads, comments, users, events);

    /**
     * Only a stored comment or reply is announced. A test that expects an announcement verifies it itself, so here
     * nothing may be left: neither for reading and refused writes, nor a second one for the same comment.
     */
    @AfterEach
    void nothingElseIsAnnounced()
    {
        verifyNoMoreInteractions(events);
    }

    @Test
    void deniedAccessReadsNoDiscussionData()
    {
        DiscussionAccessDeniedException denied = DiscussionAccessDeniedException.forReading();
        when(access.requireReadAccess(LOGIN, GROUP_ID, EVENT_ID)).thenThrow(denied);

        assertThatThrownBy(() -> facade.getEventDiscussion(LOGIN, GROUP_ID, EVENT_ID, 0, 20)).isSameAs(denied);
        verifyNoInteractions(discussions, threads, users);
    }

    @Test
    void missingDiscussionIsReportedWithoutCreatingOne()
    {
        allowAccess();
        when(discussions.findByEventIdAndGroupIdIsNullAndValidTrue(EVENT_ID)).thenReturn(List.of());

        EventDiscussion result = facade.getEventDiscussion(LOGIN, GROUP_ID, EVENT_ID, 0, 20);

        assertThat(result.eventId()).isEqualTo(EVENT_ID);
        assertThat(result.eventTitle()).isEqualTo("Training");
        assertThat(result.discussionId()).isNull();
        assertThat(result.threads().content()).isEmpty();
        assertThat(result.threads().totalElements()).isZero();
        verify(discussions, never()).save(any());
        verifyNoInteractions(threads);
    }

    @Test
    void severalValidDiscussionsAreInconsistentData()
    {
        allowAccess();
        when(discussions.findByEventIdAndGroupIdIsNullAndValidTrue(EVENT_ID))
                .thenReturn(List.of(mock(Discussion.class), mock(Discussion.class)));

        assertThatThrownBy(() -> facade.getEventDiscussion(LOGIN, GROUP_ID, EVENT_ID, 0, 20))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(threads);
    }

    @ParameterizedTest
    @CsvSource({
            "-1, 20, Page must not be negative.",
            "0, 0, Page size must be between 1 and 100.",
            "0, 101, Page size must be between 1 and 100.",
            "2147483647, 100, Page is too large."})
    void invalidPagingIsRejectedBeforeAccessCheck(int page, int size, String message)
    {
        assertThatThrownBy(() -> facade.getEventDiscussion(LOGIN, GROUP_ID, EVENT_ID, page, size))
                .isInstanceOf(InvalidInputException.class)
                .hasMessage(message);
        verifyNoInteractions(access, discussions, threads, users);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 100})
    void boundaryPageSizesAreAccepted(int size)
    {
        allowAccess();
        Discussion discussion = mock(Discussion.class);
        when(discussion.getId()).thenReturn(5L);
        when(discussions.findByEventIdAndGroupIdIsNullAndValidTrue(EVENT_ID)).thenReturn(List.of(discussion));
        when(threads.findByDiscussionIdAndValidTrue(eq(5L), any(Pageable.class)))
                .thenAnswer(call -> Page.empty(call.getArgument(1, Pageable.class)));

        EventDiscussion result = facade.getEventDiscussion(LOGIN, GROUP_ID, EVENT_ID, 0, size);

        assertThat(result.discussionId()).isEqualTo(5L);
        assertThat(result.threads().size()).isEqualTo(size);
    }

    @Test
    void deniedAccessReadsNoComments()
    {
        DiscussionAccessDeniedException denied = DiscussionAccessDeniedException.forReading();
        when(access.requireReadAccess(LOGIN, GROUP_ID, EVENT_ID)).thenThrow(denied);

        assertThatThrownBy(() -> listRoots(null, 20)).isSameAs(denied);
        verifyNoInteractions(discussions, threads, comments, users);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "NULL; 0; Page size must be between 1 and 100.",
            "NULL; 101; Page size must be between 1 and 100.",
            "%%%; 20; Cursor is invalid."}, delimiter = ';', nullValues = "NULL")
    void invalidSizeOrCursorIsRejectedBeforeAccessCheck(@Nullable String cursor, int size, String message)
    {
        assertThatThrownBy(() -> listRoots(cursor, size))
                .isInstanceOf(InvalidInputException.class)
                .hasMessage(message);
        verifyNoInteractions(access, discussions, threads, comments, users);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 100})
    void boundaryCommentPageSizesAreAccepted(int size)
    {
        allowThread();
        when(comments.findRootsBefore(eq(THREAD_ID), any(), any(), eq(Limit.of(size + 1)))).thenReturn(List.of());

        assertThat(listRoots(null, size).content()).isEmpty();
    }

    @Test
    void threadIsUnknownWhenTheEventHasNoDiscussion()
    {
        allowAccess();
        when(discussions.findByEventIdAndGroupIdIsNullAndValidTrue(EVENT_ID)).thenReturn(List.of());

        assertThatThrownBy(() -> listRoots(null, 20)).isInstanceOf(DiscussionThreadNotFoundException.class);
        verifyNoInteractions(threads, comments, users);
    }

    @Test
    void extraRowOnlySignalsAnotherPage()
    {
        allowThread();
        List<DiscussionComment> rows = List.of(comment(30L, 8L), comment(20L, 8L), comment(10L, 8L));
        when(comments.findRootsBefore(eq(THREAD_ID), any(), any(), eq(Limit.of(3)))).thenReturn(rows);
        when(comments.countValidReplies(List.of(30L, 20L))).thenReturn(List.of(new ReplyCount(20L, 4)));
        when(users.findUserSummaries(Set.of(8L))).thenReturn(List.of(new UserSummary(8L, "Petr")));

        CommentPage page = listRoots(null, 2);

        assertThat(page.content()).extracting(CommentView::id).containsExactly(30L, 20L);
        assertThat(page.content()).extracting(CommentView::replyCount).containsExactly(0L, 4L);
        assertThat(page.nextCursor()).isEqualTo(new CommentCursor(CREATED, 20L).encode());
    }

    @Test
    void emptyLevelNeedsNoFollowUpQueries()
    {
        allowThread();
        when(comments.findRootsBefore(eq(THREAD_ID), any(), any(), any())).thenReturn(List.of());

        CommentPage page = listRoots(null, 20);

        assertThat(page.content()).isEmpty();
        assertThat(page.nextCursor()).isNull();
        verify(comments, never()).countValidReplies(any());
        verifyNoInteractions(users);
    }

    @Test
    void repeatedAuthorsAreLoadedOnceByDistinctIds()
    {
        allowThread();
        List<DiscussionComment> rows = List.of(comment(30L, 8L), comment(20L, 9L), comment(10L, 8L));
        when(comments.findRootsBefore(eq(THREAD_ID), any(), any(), any())).thenReturn(rows);
        when(users.findUserSummaries(Set.of(8L, 9L)))
                .thenReturn(List.of(new UserSummary(8L, "Petr"), new UserSummary(9L, "Jana")));

        CommentPage page = listRoots(null, 20);

        assertThat(page.content()).extracting(view -> view.author().displayName())
                .containsExactly("Petr", "Jana", "Petr");
        verify(users).findUserSummaries(Set.of(8L, 9L));
        verifyNoMoreInteractions(users);
    }

    @Test
    void missingAuthorIsInconsistentData()
    {
        allowThread();
        List<DiscussionComment> rows = List.of(comment(30L, 8L));
        when(comments.findRootsBefore(eq(THREAD_ID), any(), any(), any())).thenReturn(rows);
        when(users.findUserSummaries(Set.of(8L))).thenReturn(List.of());

        assertThatThrownBy(() -> listRoots(null, 20)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void deniedAccessToTheGroupReadsNoDiscussionData()
    {
        DiscussionAccessDeniedException denied = DiscussionAccessDeniedException.forReading();
        when(groupAccess.requireReadAccess(LOGIN, GROUP_ID)).thenThrow(denied);

        assertThatThrownBy(() -> facade.getGroupDiscussion(LOGIN, GROUP_ID, 0, 20)).isSameAs(denied);
        assertThatThrownBy(() -> listGroupRoots(null, 20)).isSameAs(denied);
        verifyNoInteractions(discussions, threads, comments, users);
    }

    /**
     * An event with the same number as the group has its own discussion, which must not be shown.
     */
    @Test
    void readsThreadsOfTheDiscussionOfTheGroup()
    {
        allowGroupDiscussion();
        DiscussionThread thread = mock(DiscussionThread.class);
        when(thread.getId()).thenReturn(THREAD_ID);
        when(thread.getTitle()).thenReturn("Equipment");
        when(thread.getAuthorId()).thenReturn(8L);
        when(thread.getDataInfo()).thenReturn(DataInfo.forSystemCreation(CREATED));
        when(threads.findByDiscussionIdAndValidTrue(eq(6L), any(Pageable.class)))
                .thenAnswer(call -> new PageImpl<>(List.of(thread), call.getArgument(1, Pageable.class), 3));
        when(users.findUserSummaries(Set.of(8L))).thenReturn(List.of(new UserSummary(8L, "Petr")));

        GroupDiscussion result = facade.getGroupDiscussion(LOGIN, GROUP_ID, 1, 2);

        assertThat(result.groupId()).isEqualTo(GROUP_ID);
        assertThat(result.discussionId()).isEqualTo(6L);
        assertThat(result.threads().content())
                .containsExactly(new ThreadSummary(THREAD_ID, "Equipment", new UserSummary(8L, "Petr"), CREATED));
        assertThat(result.threads().page()).isEqualTo(1);
        assertThat(result.threads().size()).isEqualTo(2);
        assertThat(result.threads().totalElements()).isEqualTo(3);
        assertThat(result.threads().totalPages()).isEqualTo(2);
        verifyNoInteractions(access, comments);
    }

    @Test
    void missingDiscussionOfTheGroupIsReportedWithoutCreatingOne()
    {
        when(discussions.findByGroupIdAndEventIdIsNullAndValidTrue(GROUP_ID)).thenReturn(List.of());

        GroupDiscussion result = facade.getGroupDiscussion(LOGIN, GROUP_ID, 0, 20);

        assertThat(result.groupId()).isEqualTo(GROUP_ID);
        assertThat(result.discussionId()).isNull();
        assertThat(result.threads().content()).isEmpty();
        assertThat(result.threads().totalElements()).isZero();
        verify(discussions, never()).save(any());
        verifyNoInteractions(threads);
    }

    @Test
    void severalValidDiscussionsOfTheGroupStopTheReading()
    {
        when(discussions.findByGroupIdAndEventIdIsNullAndValidTrue(GROUP_ID))
                .thenReturn(List.of(mock(Discussion.class), mock(Discussion.class)));

        assertThatThrownBy(() -> facade.getGroupDiscussion(LOGIN, GROUP_ID, 0, 20))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> listGroupRoots(null, 20)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(threads, comments);
    }

    @ParameterizedTest
    @CsvSource({
            "-1, 20, Page must not be negative.",
            "0, 0, Page size must be between 1 and 100.",
            "0, 101, Page size must be between 1 and 100.",
            "2147483647, 100, Page is too large."})
    void invalidPagingOfTheGroupIsRejectedBeforeAccessCheck(int page, int size, String message)
    {
        assertThatThrownBy(() -> facade.getGroupDiscussion(LOGIN, GROUP_ID, page, size))
                .isInstanceOf(InvalidInputException.class)
                .hasMessage(message);
        verifyNoInteractions(groupAccess, discussions, threads, users);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "NULL; 0; Page size must be between 1 and 100.",
            "NULL; 101; Page size must be between 1 and 100.",
            "%%%; 20; Cursor is invalid."}, delimiter = ';', nullValues = "NULL")
    void invalidSizeOrCursorOfTheGroupIsRejectedBeforeAccessCheck(@Nullable String cursor, int size, String message)
    {
        assertThatThrownBy(() -> listGroupRoots(cursor, size))
                .isInstanceOf(InvalidInputException.class)
                .hasMessage(message);
        verifyNoInteractions(groupAccess, discussions, threads, comments, users);
    }

    @Test
    void readsCommentsOfAThreadOfTheGroup()
    {
        allowGroupDiscussion();
        when(threads.findByIdAndDiscussionIdAndValidTrue(THREAD_ID, 6L))
                .thenReturn(Optional.of(mock(DiscussionThread.class)));
        List<DiscussionComment> rows = List.of(comment(30L, 8L), comment(20L, 8L));
        when(comments.findRootsBefore(eq(THREAD_ID), any(), any(), eq(Limit.of(2)))).thenReturn(rows);
        when(comments.countValidReplies(List.of(30L))).thenReturn(List.of(new ReplyCount(30L, 4)));
        when(users.findUserSummaries(Set.of(8L))).thenReturn(List.of(new UserSummary(8L, "Petr")));

        CommentPage page = listGroupRoots(null, 1);

        assertThat(page.content())
                .containsExactly(new CommentView(30L, THREAD_ID, null, "Text", new UserSummary(8L, "Petr"), CREATED, 4));
        assertThat(page.nextCursor()).isEqualTo(new CommentCursor(CREATED, 30L).encode());
        verifyNoInteractions(access);
    }

    /**
     * The thread belongs to the discussion of an event with the same number as the group.
     */
    @Test
    void threadOfAnotherDiscussionIsUnknownInTheGroup()
    {
        allowGroupDiscussion();
        when(threads.findByIdAndDiscussionIdAndValidTrue(THREAD_ID, 5L))
                .thenReturn(Optional.of(mock(DiscussionThread.class)));
        when(threads.findByIdAndDiscussionIdAndValidTrue(THREAD_ID, 6L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> listGroupRoots(null, 20)).isInstanceOf(DiscussionThreadNotFoundException.class);
        verifyNoInteractions(comments, users);
    }

    @Test
    void threadIsUnknownWhenTheGroupHasNoDiscussion()
    {
        when(discussions.findByGroupIdAndEventIdIsNullAndValidTrue(GROUP_ID)).thenReturn(List.of());

        assertThatThrownBy(() -> listGroupRoots(null, 20)).isInstanceOf(DiscussionThreadNotFoundException.class);
        verify(discussions, never()).save(any());
        verifyNoInteractions(threads, comments, users);
    }

    @Test
    void parentHasToBelongToTheThreadOfTheGroup()
    {
        allowGroupDiscussion();
        when(threads.findByIdAndDiscussionIdAndValidTrue(THREAD_ID, 6L))
                .thenReturn(Optional.of(mock(DiscussionThread.class)));
        when(comments.existsByIdAndThreadIdAndValidTrue(30L, THREAD_ID)).thenReturn(false);

        assertThatThrownBy(() -> facade.listGroupComments(LOGIN, GROUP_ID, THREAD_ID, 30L, null, 20))
                .isInstanceOf(DiscussionCommentNotFoundException.class);
        verify(comments, never()).findRepliesBefore(any(), any(), any(), any(), any());
    }

    @Test
    void createsThreadInTheDiscussionOfTheEvent()
    {
        allowWriteAccess();
        allowDiscussion();
        storeThreads();
        when(users.findUserSummaries(Set.of(8L))).thenReturn(List.of(new UserSummary(8L, "Petr")));

        ThreadSummary result = facade.createThread(LOGIN, GROUP_ID, EVENT_ID, "  Transport \n");

        ArgumentCaptor<DiscussionThread> saved = ArgumentCaptor.forClass(DiscussionThread.class);
        verify(threads).save(saved.capture());
        assertThat(saved.getValue().getDiscussionId()).isEqualTo(5L);
        assertThat(saved.getValue().getAuthorId()).isEqualTo(8L);
        assertThat(saved.getValue().getTitle()).isEqualTo("Transport");
        assertThat(result.id()).isEqualTo(THREAD_ID);
        assertThat(result.title()).isEqualTo("Transport");
        assertThat(result.author()).isEqualTo(new UserSummary(8L, "Petr"));
        assertThat(result.createdAt()).isEqualTo(saved.getValue().getDataInfo().getCreated());
        // The database keeps microseconds; a finer time would differ from the one returned by the list.
        assertThat(result.createdAt().getNano() % 1000).isZero();
    }

    @Test
    void deniedWriteAccessWinsOverInvalidTitle()
    {
        DiscussionAccessDeniedException denied = DiscussionAccessDeniedException.forContributing();
        when(access.requireWriteAccess(LOGIN, GROUP_ID, EVENT_ID)).thenThrow(denied);

        assertThatThrownBy(() -> facade.createThread(LOGIN, GROUP_ID, EVENT_ID, null)).isSameAs(denied);
        verifyNoInteractions(discussions, threads, users);
    }

    @Test
    void invalidTitleIsRejectedBeforeLookingForTheDiscussion()
    {
        allowWriteAccess();

        assertThatThrownBy(() -> facade.createThread(LOGIN, GROUP_ID, EVENT_ID, "  "))
                .isInstanceOf(InvalidInputException.class);
        verifyNoInteractions(discussions, threads);
    }

    @Test
    void threadNeedsAnExistingDiscussion()
    {
        allowWriteAccess();
        when(discussions.findByEventIdAndGroupIdIsNullAndValidTrue(EVENT_ID)).thenReturn(List.of());

        assertThatThrownBy(() -> facade.createThread(LOGIN, GROUP_ID, EVENT_ID, "Transport"))
                .isInstanceOf(DiscussionNotFoundException.class);
        verify(threads, never()).save(any());
    }

    @Test
    void severalValidDiscussionsStopTheWrite()
    {
        allowWriteAccess();
        when(discussions.findByEventIdAndGroupIdIsNullAndValidTrue(EVENT_ID))
                .thenReturn(List.of(mock(Discussion.class), mock(Discussion.class)));

        assertThatThrownBy(() -> facade.createThread(LOGIN, GROUP_ID, EVENT_ID, "Transport"))
                .isInstanceOf(IllegalStateException.class);
        verify(threads, never()).save(any());
    }

    /**
     * An event with the same number as the group has its own discussion, which must not be used.
     */
    @Test
    void createsThreadInTheDiscussionOfTheGroup()
    {
        when(groupAccess.requireWriteAccess(LOGIN, GROUP_ID)).thenReturn(8L);
        allowGroupDiscussion();
        storeThreads();
        when(users.findUserSummaries(Set.of(8L))).thenReturn(List.of(new UserSummary(8L, "Petr")));

        ThreadSummary result = facade.createGroupThread(LOGIN, GROUP_ID, "  Equipment \n");

        ArgumentCaptor<DiscussionThread> saved = ArgumentCaptor.forClass(DiscussionThread.class);
        verify(threads).save(saved.capture());
        assertThat(saved.getValue().getDiscussionId()).isEqualTo(6L);
        assertThat(saved.getValue().getAuthorId()).isEqualTo(8L);
        assertThat(saved.getValue().getTitle()).isEqualTo("Equipment");
        assertThat(saved.getValue().isValid()).isTrue();
        assertThat(result).isEqualTo(new ThreadSummary(THREAD_ID, "Equipment", new UserSummary(8L, "Petr"),
                saved.getValue().getDataInfo().getCreated()));
        verifyNoInteractions(access, comments);
    }

    @Test
    void deniedAccessToTheGroupWinsOverInvalidTitle()
    {
        DiscussionAccessDeniedException denied = DiscussionAccessDeniedException.forContributing();
        when(groupAccess.requireWriteAccess(LOGIN, GROUP_ID)).thenThrow(denied);

        assertThatThrownBy(() -> facade.createGroupThread(LOGIN, GROUP_ID, null)).isSameAs(denied);
        verifyNoInteractions(discussions, threads, users);
    }

    @Test
    void invalidTitleIsRejectedBeforeLookingForTheDiscussionOfTheGroup()
    {
        when(groupAccess.requireWriteAccess(LOGIN, GROUP_ID)).thenReturn(8L);

        assertThatThrownBy(() -> facade.createGroupThread(LOGIN, GROUP_ID, "  "))
                .isInstanceOf(InvalidInputException.class);
        verifyNoInteractions(discussions, threads);
    }

    @Test
    void groupThreadNeedsAnExistingDiscussionAndCreatesNone()
    {
        when(groupAccess.requireWriteAccess(LOGIN, GROUP_ID)).thenReturn(8L);
        when(discussions.findByGroupIdAndEventIdIsNullAndValidTrue(GROUP_ID)).thenReturn(List.of());

        assertThatThrownBy(() -> facade.createGroupThread(LOGIN, GROUP_ID, "Equipment"))
                .isInstanceOf(DiscussionNotFoundException.class);
        verify(discussions, never()).save(any());
        verifyNoInteractions(threads);
    }

    @Test
    void severalValidDiscussionsOfTheGroupStopTheWrite()
    {
        when(groupAccess.requireWriteAccess(LOGIN, GROUP_ID)).thenReturn(8L);
        when(discussions.findByGroupIdAndEventIdIsNullAndValidTrue(GROUP_ID))
                .thenReturn(List.of(mock(Discussion.class), mock(Discussion.class)));

        assertThatThrownBy(() -> facade.createGroupThread(LOGIN, GROUP_ID, "Equipment"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Group 2 has more than one valid discussion");
        verifyNoInteractions(threads);
    }

    @Test
    void addsTopLevelCommentToTheThread()
    {
        allowWriteAccess();
        allowDiscussion();
        when(threads.findByIdAndDiscussionIdAndValidTrue(THREAD_ID, 5L))
                .thenReturn(Optional.of(mock(DiscussionThread.class)));
        when(comments.save(any())).thenAnswer(call ->
        {
            DiscussionComment comment = call.getArgument(0);
            ReflectionTestUtils.setField(comment, "id", 41L);

            return comment;
        });
        when(users.findUserSummaries(Set.of(8L))).thenReturn(List.of(new UserSummary(8L, "Petr")));

        CommentView result = facade.createComment(LOGIN, GROUP_ID, EVENT_ID, THREAD_ID, "  Where?\nWhen? \n");

        ArgumentCaptor<DiscussionComment> saved = ArgumentCaptor.forClass(DiscussionComment.class);
        verify(comments).save(saved.capture());
        assertThat(saved.getValue().getThreadId()).isEqualTo(THREAD_ID);
        assertThat(saved.getValue().getParentId()).isNull();
        assertThat(saved.getValue().getAuthorId()).isEqualTo(8L);
        OffsetDateTime createdAt = saved.getValue().getDataInfo().getCreated();
        assertThat(result).isEqualTo(new CommentView(41L, THREAD_ID, null, "Where?\nWhen?",
                new UserSummary(8L, "Petr"), createdAt, 0));
        // The database keeps microseconds; a finer time would differ from the one returned by the list.
        assertThat(createdAt.getNano() % 1000).isZero();
        verify(threads, never()).save(any());
        verify(events).publishEvent(new CommentCreated(EVENT_ID, 5L, result));
    }

    @Test
    void deniedWriteAccessWinsOverInvalidComment()
    {
        DiscussionAccessDeniedException denied = DiscussionAccessDeniedException.forContributing();
        when(access.requireWriteAccess(LOGIN, GROUP_ID, EVENT_ID)).thenThrow(denied);

        assertThatThrownBy(() -> facade.createComment(LOGIN, GROUP_ID, EVENT_ID, THREAD_ID, null)).isSameAs(denied);
        verifyNoInteractions(discussions, threads, comments, users);
    }

    @Test
    void invalidCommentIsRejectedBeforeLookingForTheThread()
    {
        allowWriteAccess();

        assertThatThrownBy(() -> facade.createComment(LOGIN, GROUP_ID, EVENT_ID, THREAD_ID, " \n "))
                .isInstanceOf(InvalidInputException.class);
        verifyNoInteractions(discussions, threads, comments);
    }

    @Test
    void commentNeedsAThreadOfTheDiscussion()
    {
        allowWriteAccess();
        allowDiscussion();
        when(threads.findByIdAndDiscussionIdAndValidTrue(THREAD_ID, 5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.createComment(LOGIN, GROUP_ID, EVENT_ID, THREAD_ID, "Where?"))
                .isInstanceOf(DiscussionThreadNotFoundException.class);
        verifyNoInteractions(comments);
    }

    @Test
    void commentNeedsAnExistingDiscussion()
    {
        allowWriteAccess();
        when(discussions.findByEventIdAndGroupIdIsNullAndValidTrue(EVENT_ID)).thenReturn(List.of());

        assertThatThrownBy(() -> facade.createComment(LOGIN, GROUP_ID, EVENT_ID, THREAD_ID, "Where?"))
                .isInstanceOf(DiscussionThreadNotFoundException.class);
        verifyNoInteractions(threads, comments);
    }

    @Test
    void addsReplyToTheGivenComment()
    {
        allowWriteAccess();
        allowDiscussion();
        when(threads.findByIdAndDiscussionIdAndValidTrue(THREAD_ID, 5L))
                .thenReturn(Optional.of(mock(DiscussionThread.class)));
        DiscussionComment parent = DiscussionComment.createTopLevel(THREAD_ID, 9L, "Where?", CREATED);
        ReflectionTestUtils.setField(parent, "id", 41L);
        when(comments.findValidForReply(41L, THREAD_ID)).thenReturn(Optional.of(parent));
        when(comments.save(any())).thenAnswer(call ->
        {
            DiscussionComment reply = call.getArgument(0);
            ReflectionTestUtils.setField(reply, "id", 42L);

            return reply;
        });
        when(users.findUserSummaries(Set.of(8L))).thenReturn(List.of(new UserSummary(8L, "Petr")));

        CommentView result = facade.createReply(LOGIN, GROUP_ID, EVENT_ID, THREAD_ID, 41L, " Here \n");

        ArgumentCaptor<DiscussionComment> saved = ArgumentCaptor.forClass(DiscussionComment.class);
        verify(comments).save(saved.capture());
        assertThat(saved.getValue().getAuthorId()).isEqualTo(8L);
        OffsetDateTime createdAt = saved.getValue().getDataInfo().getCreated();
        assertThat(result).isEqualTo(new CommentView(42L, THREAD_ID, 41L, "Here", new UserSummary(8L, "Petr"),
                createdAt, 0));
        assertThat(createdAt.getNano() % 1000).isZero();
        verify(events).publishEvent(new CommentCreated(EVENT_ID, 5L, result));
    }

    @Test
    void commentThatCannotBeStoredIsNotAnnounced()
    {
        allowWriteAccess();
        allowDiscussion();
        when(threads.findByIdAndDiscussionIdAndValidTrue(THREAD_ID, 5L))
                .thenReturn(Optional.of(mock(DiscussionThread.class)));
        DataIntegrityViolationException failure = new DataIntegrityViolationException("Simulated failure");
        when(comments.save(any())).thenThrow(failure);

        assertThatThrownBy(() -> facade.createComment(LOGIN, GROUP_ID, EVENT_ID, THREAD_ID, "Where?"))
                .isSameAs(failure);
    }

    @Test
    void deniedWriteAccessWinsOverInvalidReply()
    {
        DiscussionAccessDeniedException denied = DiscussionAccessDeniedException.forContributing();
        when(access.requireWriteAccess(LOGIN, GROUP_ID, EVENT_ID)).thenThrow(denied);

        assertThatThrownBy(() -> facade.createReply(LOGIN, GROUP_ID, EVENT_ID, THREAD_ID, 41L, null))
                .isSameAs(denied);
        verifyNoInteractions(discussions, threads, comments, users);
    }

    @Test
    void invalidReplyIsRejectedBeforeLookingForThePlace()
    {
        allowWriteAccess();

        assertThatThrownBy(() -> facade.createReply(LOGIN, GROUP_ID, EVENT_ID, THREAD_ID, 41L, " \n "))
                .isInstanceOf(InvalidInputException.class);
        verifyNoInteractions(discussions, threads, comments);
    }

    @Test
    void replyNeedsAThreadBeforeItsParent()
    {
        allowWriteAccess();
        allowDiscussion();
        when(threads.findByIdAndDiscussionIdAndValidTrue(THREAD_ID, 5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.createReply(LOGIN, GROUP_ID, EVENT_ID, THREAD_ID, 41L, "Here"))
                .isInstanceOf(DiscussionThreadNotFoundException.class);
        verifyNoInteractions(comments);
    }

    @Test
    void replyWithoutAValidParentIsNotStored()
    {
        allowWriteAccess();
        allowDiscussion();
        when(threads.findByIdAndDiscussionIdAndValidTrue(THREAD_ID, 5L))
                .thenReturn(Optional.of(mock(DiscussionThread.class)));
        when(comments.findValidForReply(41L, THREAD_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.createReply(LOGIN, GROUP_ID, EVENT_ID, THREAD_ID, 41L, "Here"))
                .isInstanceOf(DiscussionCommentNotFoundException.class);
        verify(comments, never()).save(any());
    }

    /**
     * An event with the identifier of the group has its own discussion, which must not be used. A comment of a group
     * is not announced, because the open streams only belong to events (US-07-09).
     */
    @Test
    void addsTopLevelCommentToTheThreadOfTheGroup()
    {
        allowGroupThread();
        storeComments(41L);

        CommentView result = facade.createGroupComment(LOGIN, GROUP_ID, THREAD_ID, "  Who brings balls?\n");

        ArgumentCaptor<DiscussionComment> saved = ArgumentCaptor.forClass(DiscussionComment.class);
        verify(comments).save(saved.capture());
        assertThat(saved.getValue().getThreadId()).isEqualTo(THREAD_ID);
        assertThat(saved.getValue().getParentId()).isNull();
        assertThat(saved.getValue().getAuthorId()).isEqualTo(8L);
        assertThat(saved.getValue().isValid()).isTrue();
        assertThat(result).isEqualTo(new CommentView(41L, THREAD_ID, null, "Who brings balls?",
                new UserSummary(8L, "Petr"), saved.getValue().getDataInfo().getCreated(), 0));
        verify(threads, never()).save(any());
        verifyNoInteractions(access);
    }

    @Test
    void deniedAccessToTheGroupWinsOverInvalidComment()
    {
        DiscussionAccessDeniedException denied = DiscussionAccessDeniedException.forContributing();
        when(groupAccess.requireWriteAccess(LOGIN, GROUP_ID)).thenThrow(denied);

        assertThatThrownBy(() -> facade.createGroupComment(LOGIN, GROUP_ID, THREAD_ID, null)).isSameAs(denied);
        assertThatThrownBy(() -> facade.createGroupReply(LOGIN, GROUP_ID, THREAD_ID, 41L, null)).isSameAs(denied);
        verifyNoInteractions(discussions, threads, comments, users);
    }

    @Test
    void invalidCommentIsRejectedBeforeLookingForTheThreadOfTheGroup()
    {
        when(groupAccess.requireWriteAccess(LOGIN, GROUP_ID)).thenReturn(8L);

        assertThatThrownBy(() -> facade.createGroupComment(LOGIN, GROUP_ID, THREAD_ID, " \n "))
                .isInstanceOf(InvalidInputException.class);
        assertThatThrownBy(() -> facade.createGroupReply(LOGIN, GROUP_ID, THREAD_ID, 41L, " \n "))
                .isInstanceOf(InvalidInputException.class);
        verifyNoInteractions(discussions, threads, comments);
    }

    /**
     * The thread exists in the discussion of the event with the identifier of the group, not in that of the group.
     */
    @Test
    void contributionNeedsAThreadOfTheGroup()
    {
        when(groupAccess.requireWriteAccess(LOGIN, GROUP_ID)).thenReturn(8L);
        allowGroupDiscussion();
        when(threads.findByIdAndDiscussionIdAndValidTrue(THREAD_ID, 5L))
                .thenReturn(Optional.of(mock(DiscussionThread.class)));

        assertThatThrownBy(() -> facade.createGroupComment(LOGIN, GROUP_ID, THREAD_ID, "Where?"))
                .isInstanceOf(DiscussionThreadNotFoundException.class);
        assertThatThrownBy(() -> facade.createGroupReply(LOGIN, GROUP_ID, THREAD_ID, 41L, "Here"))
                .isInstanceOf(DiscussionThreadNotFoundException.class);
        verifyNoInteractions(comments);
    }

    @Test
    void contributionNeedsAnExistingDiscussionOfTheGroupAndCreatesNone()
    {
        when(groupAccess.requireWriteAccess(LOGIN, GROUP_ID)).thenReturn(8L);
        when(discussions.findByGroupIdAndEventIdIsNullAndValidTrue(GROUP_ID)).thenReturn(List.of());

        assertThatThrownBy(() -> facade.createGroupComment(LOGIN, GROUP_ID, THREAD_ID, "Where?"))
                .isInstanceOf(DiscussionThreadNotFoundException.class);
        assertThatThrownBy(() -> facade.createGroupReply(LOGIN, GROUP_ID, THREAD_ID, 41L, "Here"))
                .isInstanceOf(DiscussionThreadNotFoundException.class);
        verify(discussions, never()).save(any());
        verifyNoInteractions(threads, comments);
    }

    /**
     * The parent is itself a reply here. The new reply refers to it, not to the top-level comment above it.
     */
    @Test
    void addsReplyToTheGivenCommentOfTheGroup()
    {
        allowGroupThread();
        storeComments(43L);
        DiscussionComment root = DiscussionComment.createTopLevel(THREAD_ID, 9L, "Who?", CREATED);
        ReflectionTestUtils.setField(root, "id", 41L);
        DiscussionComment parent = DiscussionComment.createReply(root, 9L, "Me", CREATED);
        ReflectionTestUtils.setField(parent, "id", 42L);
        when(comments.findValidForReply(42L, THREAD_ID)).thenReturn(Optional.of(parent));

        CommentView result = facade.createGroupReply(LOGIN, GROUP_ID, THREAD_ID, 42L, " Thanks \n");

        ArgumentCaptor<DiscussionComment> saved = ArgumentCaptor.forClass(DiscussionComment.class);
        verify(comments).save(saved.capture());
        assertThat(saved.getValue().getThreadId()).isEqualTo(THREAD_ID);
        assertThat(saved.getValue().getAuthorId()).isEqualTo(8L);
        assertThat(result).isEqualTo(new CommentView(43L, THREAD_ID, 42L, "Thanks", new UserSummary(8L, "Petr"),
                saved.getValue().getDataInfo().getCreated(), 0));
        verifyNoInteractions(access);
    }

    /**
     * A reply that lost its parent is refused and never stored as a top-level comment.
     */
    @Test
    void replyWithoutAValidParentIsNotStoredInTheGroup()
    {
        allowGroupThread();
        when(comments.findValidForReply(41L, THREAD_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.createGroupReply(LOGIN, GROUP_ID, THREAD_ID, 41L, "Here"))
                .isInstanceOf(DiscussionCommentNotFoundException.class);
        verify(comments, never()).save(any());
    }

    private CommentPage listRoots(@Nullable String cursor, int size)
    {
        return facade.listComments(LOGIN, GROUP_ID, EVENT_ID, THREAD_ID, null, cursor, size);
    }

    private void allowThread()
    {
        allowAccess();
        Discussion discussion = mock(Discussion.class);
        when(discussion.getId()).thenReturn(5L);
        when(discussions.findByEventIdAndGroupIdIsNullAndValidTrue(EVENT_ID)).thenReturn(List.of(discussion));
        when(threads.findByIdAndDiscussionIdAndValidTrue(THREAD_ID, 5L))
                .thenReturn(Optional.of(mock(DiscussionThread.class)));
    }

    private CommentPage listGroupRoots(@Nullable String cursor, int size)
    {
        return facade.listGroupComments(LOGIN, GROUP_ID, THREAD_ID, null, cursor, size);
    }

    /**
     * Gives the group discussion 6 and the event of the same number discussion 5.
     */
    private void allowGroupDiscussion()
    {
        Discussion ofTheGroup = discussion(6L);
        Discussion ofAnEvent = discussion(5L);
        when(discussions.findByGroupIdAndEventIdIsNullAndValidTrue(GROUP_ID)).thenReturn(List.of(ofTheGroup));
        when(discussions.findByEventIdAndGroupIdIsNullAndValidTrue(GROUP_ID)).thenReturn(List.of(ofAnEvent));
    }

    /**
     * Lets user 8 contribute to the thread of the discussion of the group.
     */
    private void allowGroupThread()
    {
        when(groupAccess.requireWriteAccess(LOGIN, GROUP_ID)).thenReturn(8L);
        allowGroupDiscussion();
        when(threads.findByIdAndDiscussionIdAndValidTrue(THREAD_ID, 6L))
                .thenReturn(Optional.of(mock(DiscussionThread.class)));
    }

    private void allowWriteAccess()
    {
        when(access.requireWriteAccess(LOGIN, GROUP_ID, EVENT_ID))
                .thenReturn(new EventWriteAccess(new EventSummary(EVENT_ID, "Training"), 8L));
    }

    private void allowDiscussion()
    {
        Discussion discussion = discussion(5L);
        when(discussions.findByEventIdAndGroupIdIsNullAndValidTrue(EVENT_ID)).thenReturn(List.of(discussion));
    }

    /**
     * Simulates the database assigning the identifier of a comment stored by user 8.
     */
    private void storeComments(long id)
    {
        when(comments.save(any())).thenAnswer(call ->
        {
            DiscussionComment comment = call.getArgument(0);
            ReflectionTestUtils.setField(comment, "id", id);

            return comment;
        });
        when(users.findUserSummaries(Set.of(8L))).thenReturn(List.of(new UserSummary(8L, "Petr")));
    }

    /**
     * Simulates the database assigning the identifier of a stored thread.
     */
    private void storeThreads()
    {
        when(threads.save(any())).thenAnswer(call ->
        {
            DiscussionThread thread = call.getArgument(0);
            ReflectionTestUtils.setField(thread, "id", THREAD_ID);

            return thread;
        });
    }

    private static Discussion discussion(long id)
    {
        Discussion discussion = mock(Discussion.class);
        when(discussion.getId()).thenReturn(id);

        return discussion;
    }

    private static DiscussionComment comment(long id, long authorId)
    {
        DiscussionComment comment = mock(DiscussionComment.class);
        when(comment.getId()).thenReturn(id);
        when(comment.getThreadId()).thenReturn(THREAD_ID);
        // A mock would return zero, which is not a top-level comment.
        when(comment.getParentId()).thenReturn(null);
        when(comment.getAuthorId()).thenReturn(authorId);
        when(comment.getContent()).thenReturn("Text");
        when(comment.getDataInfo()).thenReturn(DataInfo.forSystemCreation(CREATED));

        return comment;
    }

    private void allowAccess()
    {
        when(access.requireReadAccess(LOGIN, GROUP_ID, EVENT_ID))
                .thenReturn(new EventSummary(EVENT_ID, "Training"));
    }
}
