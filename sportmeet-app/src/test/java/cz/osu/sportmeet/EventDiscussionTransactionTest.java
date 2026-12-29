package cz.osu.sportmeet;

import cz.osu.sportmeet.discussion.persistence.entity.Discussion;
import cz.osu.sportmeet.discussion.persistence.repository.DiscussionRepository;
import cz.osu.sportmeet.event.application.EventFacade;
import cz.osu.sportmeet.event.application.dto.CreateEventInput;
import cz.osu.sportmeet.group.application.GroupFacade;
import cz.osu.sportmeet.group.application.dto.CreateGroupInput;
import cz.osu.sportmeet.user.persistence.entity.User;
import cz.osu.sportmeet.user.persistence.repository.UserRepository;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * An event and its discussion are created together or not at all.
 * The discussion repository is replaced by a failing mock; the already inserted event must be rolled back.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest
@ActiveProfiles("test")
class EventDiscussionTransactionTest
{
    @Autowired
    private GroupFacade groupFacade;

    @Autowired
    private EventFacade eventFacade;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private DiscussionRepository discussionRepository;

    @Test
    void failedDiscussionRollsBackTheEvent()
    {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String login = "rollback" + suffix;
        String title = "Rollback " + suffix;
        userRepository.saveAndFlush(User.create(login, "Founder", login + "@example.com", "encoded",
                OffsetDateTime.now(ZoneOffset.UTC)));
        Long groupId = groupFacade.createGroup(login, new CreateGroupInput("Group " + suffix, null, null)).id();
        Long versionBefore = groupVersion(groupId);
        DataIntegrityViolationException failure =
                new DataIntegrityViolationException("Simulated discussion failure");
        AtomicReference<@Nullable Integer> eventsInsideTransaction = new AtomicReference<>();
        when(discussionRepository.save(any(Discussion.class))).thenAnswer(invocation ->
        {
            eventsInsideTransaction.set(eventCount(title));
            throw failure;
        });
        OffsetDateTime startsAt = OffsetDateTime.now(ZoneOffset.UTC).plusDays(3);
        CreateEventInput input = new CreateEventInput(title, null, "Sport hall", startsAt, startsAt.plusHours(2),
                startsAt.minusDays(1), null);

        assertThatThrownBy(() -> eventFacade.createEvent(login, groupId, input)).isSameAs(failure);

        assertThat(eventsInsideTransaction.get()).isEqualTo(1);
        assertThat(eventCount(title)).isZero();
        assertThat(groupVersion(groupId)).isEqualTo(versionBefore);
    }

    @Nullable
    private Integer eventCount(String title)
    {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM T_EVENT WHERE TITLE = ?", Integer.class, title);
    }

    @Nullable
    private Long groupVersion(Long groupId)
    {
        return jdbcTemplate.queryForObject("SELECT VERSION FROM T_GROUP WHERE ID = ?", Long.class, groupId);
    }
}
