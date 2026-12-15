package cz.osu.sportmeet;

import cz.osu.sportmeet.group.application.GroupFacade;
import cz.osu.sportmeet.group.application.dto.AddMemberInput;
import cz.osu.sportmeet.group.application.dto.CreateGroupInput;
import cz.osu.sportmeet.group.application.dto.UpdateGroupInput;
import cz.osu.sportmeet.group.persistence.entity.GroupHistory;
import cz.osu.sportmeet.group.persistence.repository.GroupHistoryRepository;
import cz.osu.sportmeet.user.persistence.entity.User;
import cz.osu.sportmeet.user.persistence.repository.UserRepository;
import org.jspecify.annotations.NullMarked;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * US-04-03 AC6, US-04-04 and UC-04 SR-04-05: a change of the group (or a new membership) and its history
 * entry are stored atomically. The history repository is replaced by a failing mock; the already flushed
 * group change, the new membership, or the ended membership must be rolled back.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest
@ActiveProfiles("test")
class GroupHistoryTransactionTest
{
    @Autowired
    private GroupFacade groupFacade;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private GroupHistoryRepository groupHistoryRepository;

    @Test
    void historyFailureRollsBackTheGroupChange()
    {
        String login = "history" + UUID.randomUUID().toString().replace("-", "");
        userRepository.saveAndFlush(User.create(login, "Owner", login + "@example.com", "encoded",
                OffsetDateTime.now(ZoneOffset.UTC)));
        Long groupId = groupFacade.createGroup(login, new CreateGroupInput("Original", null, null)).id();
        Long version = groupFacade.getGroup(login, groupId).version();
        when(groupHistoryRepository.save(any(GroupHistory.class)))
                .thenThrow(new DataIntegrityViolationException("Simulated history failure"));

        assertThatThrownBy(() -> groupFacade.updateGroup(login, groupId,
                new UpdateGroupInput("Changed", null, null, version)))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbcTemplate.queryForObject("SELECT NAME FROM T_GROUP WHERE ID = ?", String.class, groupId))
                .isEqualTo("Original");
        assertThat(groupFacade.getGroup(login, groupId).version()).isEqualTo(version);
    }

    @Test
    void historyFailureRollsBackTheNewMembership()
    {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String owner = "owner" + suffix;
        String target = "target" + suffix;
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        userRepository.saveAndFlush(User.create(owner, "Owner", owner + "@example.com", "encoded", now));
        Long targetId = userRepository.saveAndFlush(
                User.create(target, "Target", target + "@example.com", "encoded", now)).getId();
        Long groupId = groupFacade.createGroup(owner, new CreateGroupInput("Original", null, null)).id();
        when(groupHistoryRepository.save(any(GroupHistory.class)))
                .thenThrow(new DataIntegrityViolationException("Simulated history failure"));

        assertThatThrownBy(() -> groupFacade.addMember(owner, groupId, new AddMemberInput(target)))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM T_GROUP_MEMBERSHIP WHERE GROUP_ID = ? AND USER_ID = ?",
                Integer.class, groupId, targetId)).isZero();
    }

    @Test
    void historyFailureRollsBackTheEndedMembership()
    {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String owner = "owner" + suffix;
        String target = "target" + suffix;
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        userRepository.saveAndFlush(User.create(owner, "Owner", owner + "@example.com", "encoded", now));
        Long targetId = userRepository.saveAndFlush(
                User.create(target, "Target", target + "@example.com", "encoded", now)).getId();
        Long groupId = groupFacade.createGroup(owner, new CreateGroupInput("Original", null, null)).id();
        Long versionAfterAdd = groupFacade.addMember(owner, groupId, new AddMemberInput(target)).version();
        when(groupHistoryRepository.save(any(GroupHistory.class)))
                .thenThrow(new DataIntegrityViolationException("Simulated history failure"));

        assertThatThrownBy(() -> groupFacade.removeMember(owner, groupId, targetId))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT STATUS FROM T_GROUP_MEMBERSHIP WHERE GROUP_ID = ? AND USER_ID = ?",
                String.class, groupId, targetId)).isEqualTo("ACTIVE");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM T_GROUP_MEMBERSHIP WHERE GROUP_ID = ? AND USER_ID = ? AND ENDED_AT IS NULL",
                Integer.class, groupId, targetId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT VERSION FROM T_GROUP WHERE ID = ?", Long.class, groupId))
                .isEqualTo(versionAfterAdd);
    }
}
