package cz.osu.sportmeet;

import cz.osu.sportmeet.discussion.application.DiscussionFacade;
import cz.osu.sportmeet.group.domain.GroupVisibility;
import cz.osu.sportmeet.group.persistence.entity.Group;
import cz.osu.sportmeet.group.persistence.repository.GroupRepository;
import cz.osu.sportmeet.support.DiscussionTestData;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies that the number of SQL queries of a discussion page does not grow with the number of its items.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@ActiveProfiles("test")
class DiscussionQueryCountTest
{
    private static final OffsetDateTime CREATED = OffsetDateTime.parse("2026-12-20T18:00:00Z");

    @Autowired
    private DiscussionFacade discussionFacade;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private GroupRepository groupRepository;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private DiscussionTestData data;
    private String login = "";
    private long readerId;
    private long groupId;

    @BeforeEach
    void createReader()
    {
        data = new DiscussionTestData(jdbcTemplate);
        readerId = data.user("Reader");
        login = String.valueOf(jdbcTemplate.queryForObject("SELECT LOGIN FROM T_USER WHERE ID = ?", String.class,
                readerId));
        groupId = newGroup();
    }

    @Test
    void commentPageUsesConstantNumberOfQueries()
    {
        long single = commentPageQueries(1);
        long many = commentPageQueries(20);

        assertThat(single).isPositive();
        assertThat(many).isEqualTo(single);
    }

    @Test
    void threadPageUsesConstantNumberOfQueries()
    {
        long single = threadPageQueries(1);
        long many = threadPageQueries(5);

        assertThat(single).isPositive();
        assertThat(many).isEqualTo(single);
    }

    @Test
    void groupThreadPageUsesConstantNumberOfQueries()
    {
        long single = groupThreadPageQueries(1);
        // A full page of 20 threads would need one more query to count them all.
        long many = groupThreadPageQueries(19);

        assertThat(single).isPositive();
        assertThat(many).isEqualTo(single);
    }

    @Test
    void groupCommentPageUsesConstantNumberOfQueries()
    {
        long single = groupCommentPageQueries(1);
        long many = groupCommentPageQueries(20);

        assertThat(single).isPositive();
        assertThat(many).isEqualTo(single);
    }

    private long groupThreadPageQueries(int threads)
    {
        long ownGroupId = newGroup();
        long discussionId = data.groupDiscussion(ownGroupId, readerId);
        for (int i = 0; i < threads; i++)
        {
            data.thread(discussionId, data.user("Author " + i), "Thread", CREATED.plusMinutes(i));
        }

        Statistics statistics = clearedStatistics();
        assertThat(discussionFacade.getGroupDiscussion(login, ownGroupId, 0, 20).threads().content())
                .hasSize(threads);

        return statistics.getPrepareStatementCount();
    }

    private long groupCommentPageQueries(int comments)
    {
        long ownGroupId = newGroup();
        long threadId = data.thread(data.groupDiscussion(ownGroupId, readerId), readerId, "Thread", CREATED);
        for (int i = 0; i < comments; i++)
        {
            data.comment(threadId, null, data.user("Author " + i), "Text", CREATED.plusMinutes(i));
        }

        Statistics statistics = clearedStatistics();
        assertThat(discussionFacade.listGroupComments(login, ownGroupId, threadId, null, null, 20).content())
                .hasSize(comments);

        return statistics.getPrepareStatementCount();
    }

    private long newGroup()
    {
        long id = groupRepository.saveAndFlush(Group.create("Florbal", null, GroupVisibility.PRIVATE, readerId,
                CREATED)).getId();
        data.addMembership(id, readerId, "MEMBER");

        return id;
    }

    private long commentPageQueries(int comments)
    {
        long eventId = data.event(groupId, readerId, "Training");
        long threadId = data.thread(data.eventDiscussion(eventId, readerId), readerId, "Thread", CREATED);
        for (int i = 0; i < comments; i++)
        {
            data.comment(threadId, null, data.user("Author " + i), "Text", CREATED.plusMinutes(i));
        }

        Statistics statistics = clearedStatistics();
        assertThat(discussionFacade.listComments(login, groupId, eventId, threadId, null, null, 20).content())
                .hasSize(comments);

        return statistics.getPrepareStatementCount();
    }

    private long threadPageQueries(int threads)
    {
        long eventId = data.event(groupId, readerId, "Training");
        long discussionId = data.eventDiscussion(eventId, readerId);
        for (int i = 0; i < threads; i++)
        {
            data.thread(discussionId, data.user("Author " + i), "Thread", CREATED.plusMinutes(i));
        }

        Statistics statistics = clearedStatistics();
        assertThat(discussionFacade.getEventDiscussion(login, groupId, eventId, 0, 20).threads().content())
                .hasSize(threads);

        return statistics.getPrepareStatementCount();
    }

    private Statistics clearedStatistics()
    {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        return statistics;
    }
}
