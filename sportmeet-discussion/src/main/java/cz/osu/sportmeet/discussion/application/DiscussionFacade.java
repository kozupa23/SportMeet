package cz.osu.sportmeet.discussion.application;

import cz.osu.sportmeet.discussion.application.dto.CommentPage;
import cz.osu.sportmeet.discussion.application.dto.CommentView;
import cz.osu.sportmeet.discussion.application.dto.EventDiscussion;
import cz.osu.sportmeet.discussion.application.dto.GroupDiscussion;
import cz.osu.sportmeet.discussion.application.dto.ThreadSummary;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Discussion use cases. For an event: reading its discussion, founding threads, commenting in them and replying to
 * comments. A group has the same use cases of its own. No use case creates a missing discussion: an event or a group
 * without one is shown as having none, and nothing can be added to it.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public interface DiscussionFacade
{
    /**
     * Returns the discussion of an event with one page of its threads, newest first. A discussion that has not
     * been created yet is reported without an identifier and with no threads.
     *
     * @param login   login of the signed-in user
     * @param groupId organizing group
     * @param eventId event identifier
     * @param page    zero-based page index
     * @param size    page size, 1 to 100
     * @return the discussion of the event
     * @throws cz.osu.sportmeet.common.application.InvalidInputException if the paging is invalid
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionUserInactiveException if the account is
     *         not active
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionGroupNotFoundException if the group is
     *         unavailable to the user
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionAccessDeniedException if the user is not
     *         a member of a public group
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionEventNotFoundException if the group has
     *         no such valid event
     */
    EventDiscussion getEventDiscussion(String login, Long groupId, Long eventId, int page, int size);

    /**
     * Returns one page of one level of the comment tree of a thread, newest first: the top-level comments, or the
     * direct replies of a comment.
     *
     * @param login    login of the signed-in user
     * @param groupId  organizing group
     * @param eventId  event identifier
     * @param threadId thread of the discussion of the event
     * @param parentId comment whose direct replies are requested, or null for the top-level comments
     * @param cursor   cursor returned with the previous page, or null or blank for the first page
     * @param size     page size, 1 to 100
     * @return the page of comments
     * @throws cz.osu.sportmeet.common.application.InvalidInputException if the size or the cursor is invalid
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionUserInactiveException if the account is
     *         not active
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionGroupNotFoundException if the group is
     *         unavailable to the user
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionAccessDeniedException if the user is not
     *         a member of a public group
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionEventNotFoundException if the group has
     *         no such valid event
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionThreadNotFoundException if the discussion
     *         of the event has no such valid thread
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionCommentNotFoundException if the thread has
     *         no such valid parent comment
     */
    CommentPage listComments(String login, Long groupId, Long eventId, Long threadId, @Nullable Long parentId,
                             @Nullable String cursor, int size);

    /**
     * Returns the discussion of a group with one page of its threads, newest first. Threads of the events of the group
     * are not included. A discussion that does not exist is reported without an identifier and with no threads.
     *
     * @param login   login of the signed-in user
     * @param groupId group identifier
     * @param page    zero-based page index
     * @param size    page size, 1 to 100
     * @return the discussion of the group
     * @throws cz.osu.sportmeet.common.application.InvalidInputException if the paging is invalid
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionUserInactiveException if the account is
     *         not active
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionGroupNotFoundException if the group is
     *         unavailable to the user
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionAccessDeniedException if the user is not
     *         a member of a public group
     * @author Radek Smiga
     * @since 0.1.0
     */
    GroupDiscussion getGroupDiscussion(String login, Long groupId, int page, int size);

    /**
     * Returns one page of one level of the comment tree of a thread of a group, in the same way as
     * {@link #listComments} does for an event.
     *
     * @param login    login of the signed-in user
     * @param groupId  group identifier
     * @param threadId thread of the discussion of the group
     * @param parentId comment whose direct replies are requested, or null for the top-level comments
     * @param cursor   cursor returned with the previous page, or null or blank for the first page
     * @param size     page size, 1 to 100
     * @return the page of comments
     * @throws cz.osu.sportmeet.common.application.InvalidInputException if the size or the cursor is invalid
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionUserInactiveException if the account is
     *         not active
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionGroupNotFoundException if the group is
     *         unavailable to the user
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionAccessDeniedException if the user is not
     *         a member of a public group
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionThreadNotFoundException if the discussion
     *         of the group has no such valid thread
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionCommentNotFoundException if the thread has
     *         no such valid parent comment
     * @author Radek Smiga
     * @since 0.1.0
     */
    CommentPage listGroupComments(String login, Long groupId, Long threadId, @Nullable Long parentId,
                                  @Nullable String cursor, int size);

    /**
     * Founds a thread in the discussion of an event. The thread has no comment yet and its title does not have to
     * be unique. The checks run in this order: access, title, discussion.
     *
     * @param login   login of the signed-in user, who becomes the author
     * @param groupId organizing group
     * @param eventId event identifier
     * @param title   submitted title, or null when it was not sent
     * @return the new thread
     * @throws cz.osu.sportmeet.common.application.InvalidInputException if the title is missing, blank, too long or
     *         contains control characters
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionUserInactiveException if the account is
     *         not active
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionGroupNotFoundException if the group is
     *         unavailable to the user
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionAccessDeniedException if the user is not
     *         a member of a public group
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionEventNotFoundException if the group has
     *         no such valid event
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionNotFoundException if the event has no
     *         valid discussion
     * @author Radek Smiga
     * @since 0.1.0
     */
    ThreadSummary createThread(String login, Long groupId, Long eventId, @Nullable String title);

    /**
     * Founds a thread in the discussion of a group. The thread has no comment yet and its title does not have to
     * be unique. The checks run in this order: access, title, discussion.
     *
     * @param login   login of the signed-in user, who becomes the author
     * @param groupId group identifier
     * @param title   submitted title, or null when it was not sent
     * @return the new thread
     * @throws cz.osu.sportmeet.common.application.InvalidInputException if the title is missing, blank, too long or
     *         contains control characters
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionUserInactiveException if the account is
     *         not active
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionGroupNotFoundException if the group is
     *         unavailable to the user
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionAccessDeniedException if the user is not
     *         a member of a public group
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionNotFoundException if the group has no
     *         valid discussion
     * @author Radek Smiga
     * @since 0.1.0
     */
    ThreadSummary createGroupThread(String login, Long groupId, @Nullable String title);

    /**
     * Adds a top-level comment, i.e. not a reply, to a thread of the discussion of an event. The same text may be
     * sent repeatedly; every call adds another comment. The checks run in this order: access, text, thread.
     *
     * @param login    login of the signed-in user, who becomes the author
     * @param groupId  organizing group
     * @param eventId  event identifier
     * @param threadId thread of the discussion of the event
     * @param content  submitted text, or null when it was not sent
     * @return the new comment
     * @throws cz.osu.sportmeet.common.application.InvalidInputException if the text is missing, blank, too long or
     *         contains control characters other than line breaks and tabs
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionUserInactiveException if the account is
     *         not active
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionGroupNotFoundException if the group is
     *         unavailable to the user
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionAccessDeniedException if the user is not
     *         a member of a public group
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionEventNotFoundException if the group has
     *         no such valid event
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionThreadNotFoundException if the discussion
     *         of the event has no such valid thread
     * @author Radek Smiga
     * @since 0.1.0
     */
    CommentView createComment(String login, Long groupId, Long eventId, Long threadId, @Nullable String content);

    /**
     * Adds a reply to a comment of a thread. The comment may itself be a reply; the depth is not limited and the
     * new reply always refers to exactly the given comment. The same text may be sent repeatedly; every call adds
     * another reply. The checks run in this order: access, text, thread, parent comment.
     *
     * @param login    login of the signed-in user, who becomes the author
     * @param groupId  organizing group
     * @param eventId  event identifier
     * @param threadId thread of the discussion of the event
     * @param parentId comment of the thread being replied to
     * @param content  submitted text, or null when it was not sent
     * @return the new reply
     * @throws cz.osu.sportmeet.common.application.InvalidInputException if the text is missing, blank, too long or
     *         contains control characters other than line breaks and tabs
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionUserInactiveException if the account is
     *         not active
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionGroupNotFoundException if the group is
     *         unavailable to the user
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionAccessDeniedException if the user is not
     *         a member of a public group
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionEventNotFoundException if the group has
     *         no such valid event
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionThreadNotFoundException if the discussion
     *         of the event has no such valid thread
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionCommentNotFoundException if the thread
     *         has no such valid comment
     * @author Radek Smiga
     * @since 0.1.0
     */
    CommentView createReply(String login, Long groupId, Long eventId, Long threadId, Long parentId,
                            @Nullable String content);

    /**
     * Adds a top-level comment to a thread of the discussion of a group, in the same way as {@link #createComment}
     * does for an event. Open streams do not learn about it yet (US-07-09). The checks run in this order: access,
     * text, thread.
     *
     * @param login    login of the signed-in user, who becomes the author
     * @param groupId  group identifier
     * @param threadId thread of the discussion of the group
     * @param content  submitted text, or null when it was not sent
     * @return the new comment
     * @throws cz.osu.sportmeet.common.application.InvalidInputException if the text is missing, blank, too long or
     *         contains control characters other than line breaks and tabs
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionUserInactiveException if the account is
     *         not active
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionGroupNotFoundException if the group is
     *         unavailable to the user
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionAccessDeniedException if the user is not
     *         a member of a public group
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionThreadNotFoundException if the discussion
     *         of the group has no such valid thread
     * @author Radek Smiga
     * @since 0.1.0
     */
    CommentView createGroupComment(String login, Long groupId, Long threadId, @Nullable String content);

    /**
     * Adds a reply to a comment of a thread of a group, in the same way as {@link #createReply} does for an event.
     * A reply without a valid parent is refused, never stored as a top-level comment. Open streams do not learn about
     * it yet (US-07-09). The checks run in this order: access, text, thread, parent comment.
     *
     * @param login    login of the signed-in user, who becomes the author
     * @param groupId  group identifier
     * @param threadId thread of the discussion of the group
     * @param parentId comment of the thread being replied to
     * @param content  submitted text, or null when it was not sent
     * @return the new reply
     * @throws cz.osu.sportmeet.common.application.InvalidInputException if the text is missing, blank, too long or
     *         contains control characters other than line breaks and tabs
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionUserInactiveException if the account is
     *         not active
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionGroupNotFoundException if the group is
     *         unavailable to the user
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionAccessDeniedException if the user is not
     *         a member of a public group
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionThreadNotFoundException if the discussion
     *         of the group has no such valid thread
     * @throws cz.osu.sportmeet.discussion.application.exception.DiscussionCommentNotFoundException if the thread
     *         has no such valid comment
     * @author Radek Smiga
     * @since 0.1.0
     */
    CommentView createGroupReply(String login, Long groupId, Long threadId, Long parentId, @Nullable String content);
}
