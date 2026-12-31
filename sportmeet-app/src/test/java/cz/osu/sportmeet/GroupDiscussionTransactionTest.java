package cz.osu.sportmeet;

import cz.osu.sportmeet.discussion.persistence.entity.Discussion;
import cz.osu.sportmeet.discussion.persistence.repository.DiscussionRepository;
import cz.osu.sportmeet.group.application.GroupFacade;
import cz.osu.sportmeet.group.application.dto.CreateGroupInput;
import cz.osu.sportmeet.support.DiscussionTestData;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * A group, the membership of its founder and its discussion are created together or not at all.
 * The discussion repository is replaced by a failing mock; the already inserted rows must be rolled back.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest
@ActiveProfiles("test")
class GroupDiscussionTransactionTest
{
    @Autowired
    private GroupFacade groupFacade;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private DiscussionRepository discussionRepository;

    @Test
    void failedDiscussionRollsBackTheGroupAndItsOwner()
    {
        DiscussionTestData data = new DiscussionTestData(jdbcTemplate);
        long founderId = data.user("Founder");
        String login = jdbcTemplate.queryForObject("SELECT LOGIN FROM T_USER WHERE ID = ?", String.class, founderId);
        assertThat(login).isNotNull();
        String name = "Rollback " + UUID.randomUUID();
        DataIntegrityViolationException failure =
                new DataIntegrityViolationException("Simulated discussion failure");
        AtomicReference<@Nullable List<Integer>> rowsInsideTransaction = new AtomicReference<>();
        when(discussionRepository.save(any(Discussion.class))).thenAnswer(invocation ->
        {
            rowsInsideTransaction.set(rows(name, founderId));
            throw failure;
        });

        assertThatThrownBy(() -> groupFacade.createGroup(login, new CreateGroupInput(name, null, null)))
                .isSameAs(failure);

        assertThat(rowsInsideTransaction.get()).containsExactly(1, 1);
        assertThat(rows(name, founderId)).containsExactly(0, 0);
    }

    /**
     * Counts the groups of the given name and the memberships of the founder.
     */
    private List<Integer> rows(String groupName, long founderId)
    {
        return List.of(
                count("SELECT COUNT(*) FROM T_GROUP WHERE NAME = ?", groupName),
                count("SELECT COUNT(*) FROM T_GROUP_MEMBERSHIP WHERE USER_ID = ?", founderId));
    }

    private int count(String sql, Object argument)
    {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class, argument);

        return value == null ? 0 : value;
    }
}
