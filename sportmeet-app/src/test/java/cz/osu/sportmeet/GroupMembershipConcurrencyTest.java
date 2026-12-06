package cz.osu.sportmeet;

import cz.osu.sportmeet.group.application.GroupFacade;
import cz.osu.sportmeet.group.application.dto.AddMemberInput;
import cz.osu.sportmeet.group.application.dto.CreateGroupInput;
import cz.osu.sportmeet.group.application.dto.GroupDetail;
import cz.osu.sportmeet.group.application.exception.AlreadyMemberException;
import cz.osu.sportmeet.group.application.exception.ConcurrentGroupModificationException;
import cz.osu.sportmeet.group.application.exception.MembershipAlreadyEndedException;
import cz.osu.sportmeet.user.persistence.entity.User;
import cz.osu.sportmeet.user.persistence.repository.UserRepository;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * US-04-04 AC12: concurrent attempts to add the same user create exactly one active membership.
 * US-04-05: concurrent removals of the same member end the membership exactly once.
 * The test is deliberately not transactional, so every thread runs its own transaction. On H2 there is no partial
 * unique index, so only the optimistic version check of the group row (forced increment) protects against duplicates.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest
@ActiveProfiles("test")
class GroupMembershipConcurrencyTest
{
    private static final int THREADS = 8;

    @Autowired
    private GroupFacade groupFacade;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void concurrentAttemptsCreateExactlyOneActiveMembership() throws Exception
    {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String owner = "owner" + suffix;
        String target = "target" + suffix;
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        userRepository.saveAndFlush(User.create(owner, "Owner", owner + "@example.com", "encoded", now));
        Long targetId = userRepository.saveAndFlush(
                User.create(target, "Target", target + "@example.com", "encoded", now)).getId();
        Long groupId = groupFacade.createGroup(owner, new CreateGroupInput("Concurrent", null, null)).id();

        Long versionBefore = jdbcTemplate.queryForObject(
                "SELECT VERSION FROM T_GROUP WHERE ID = ?", Long.class, groupId);

        CountDownLatch start = new CountDownLatch(1);
        List<Future<GroupDetail>> attempts = new ArrayList<>();
        // Closing the executor waits until every attempt has finished.
        try (ExecutorService executor = Executors.newFixedThreadPool(THREADS))
        {
            for (int i = 0; i < THREADS; i++)
            {
                attempts.add(executor.submit(() ->
                {
                    start.await();

                    return groupFacade.addMember(owner, groupId, new AddMemberInput(target));
                }));
            }
            start.countDown();
        }

        int succeeded = 0;
        int conflicts = 0;
        List<Throwable> unexpected = new ArrayList<>();
        for (Future<GroupDetail> attempt : attempts)
        {
            try
            {
                GroupDetail added = attempt.get();
                succeeded++;
                assertThat(added.version()).isEqualTo(versionBefore + 1);
            } catch (ExecutionException exception)
            {
                Throwable cause = exception.getCause();
                if (cause instanceof AlreadyMemberException
                        || cause instanceof ConcurrentGroupModificationException
                        || cause instanceof ConcurrencyFailureException)
                {
                    conflicts++;
                }
                else
                {
                    unexpected.add(cause);
                }
            }
        }

        assertThat(unexpected).isEmpty();
        assertThat(succeeded).isEqualTo(1);
        assertThat(conflicts).isEqualTo(THREADS - 1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM T_GROUP_MEMBERSHIP WHERE GROUP_ID = ? AND USER_ID = ? AND STATUS = 'ACTIVE'",
                Integer.class, groupId, targetId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT VERSION FROM T_GROUP WHERE ID = ?", Long.class, groupId))
                .isEqualTo(versionBefore + 1);
    }

    @Test
    void concurrentRemovalsEndTheMembershipExactlyOnce() throws Exception
    {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String owner = "owner" + suffix;
        String target = "target" + suffix;
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        userRepository.saveAndFlush(User.create(owner, "Owner", owner + "@example.com", "encoded", now));
        Long targetId = userRepository.saveAndFlush(
                User.create(target, "Target", target + "@example.com", "encoded", now)).getId();
        Long groupId = groupFacade.createGroup(owner, new CreateGroupInput("Concurrent", null, null)).id();
        Long versionAfterAdd = groupFacade.addMember(owner, groupId, new AddMemberInput(target)).version();

        CountDownLatch start = new CountDownLatch(1);
        List<Future<GroupDetail>> attempts = new ArrayList<>();
        // Closing the executor waits until every attempt has finished.
        try (ExecutorService executor = Executors.newFixedThreadPool(THREADS))
        {
            for (int i = 0; i < THREADS; i++)
            {
                attempts.add(executor.submit(() ->
                {
                    start.await();

                    return groupFacade.removeMember(owner, groupId, targetId);
                }));
            }
            start.countDown();
        }

        int succeeded = 0;
        int conflicts = 0;
        List<Throwable> unexpected = new ArrayList<>();
        for (Future<GroupDetail> attempt : attempts)
        {
            try
            {
                GroupDetail removed = attempt.get();
                succeeded++;
                assertThat(removed.version()).isEqualTo(versionAfterAdd + 1);
            } catch (ExecutionException exception)
            {
                Throwable cause = exception.getCause();
                if (cause instanceof MembershipAlreadyEndedException
                        || cause instanceof ConcurrentGroupModificationException
                        || cause instanceof ConcurrencyFailureException)
                {
                    conflicts++;
                }
                else
                {
                    unexpected.add(cause);
                }
            }
        }

        assertThat(unexpected).isEmpty();
        assertThat(succeeded).isEqualTo(1);
        assertThat(conflicts).isEqualTo(THREADS - 1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM T_GROUP_MEMBERSHIP WHERE GROUP_ID = ? AND USER_ID = ? AND STATUS = 'ENDED'",
                Integer.class, groupId, targetId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM T_GROUP_MEMBERSHIP WHERE GROUP_ID = ? AND USER_ID = ? AND STATUS = 'ACTIVE'",
                Integer.class, groupId, targetId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM T_GROUP_HISTORY WHERE GROUP_ID = ? AND MEMBER_USER_ID = ? "
                        + "AND ATTRIBUTE_NAME = 'MEMBERSHIP_STATUS' AND NEW_VALUE = 'ENDED'",
                Integer.class, groupId, targetId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT VERSION FROM T_GROUP WHERE ID = ?", Long.class, groupId))
                .isEqualTo(versionAfterAdd + 1);
    }
}
