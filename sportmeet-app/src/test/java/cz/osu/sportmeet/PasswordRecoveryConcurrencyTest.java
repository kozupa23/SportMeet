package cz.osu.sportmeet;

import cz.osu.sportmeet.user.api.recovery.PasswordResetFacade;
import cz.osu.sportmeet.user.application.PasswordResetTokens;
import cz.osu.sportmeet.user.domain.UserHistoryAttribute;
import cz.osu.sportmeet.user.persistence.entity.PasswordResetToken;
import cz.osu.sportmeet.user.persistence.entity.User;
import cz.osu.sportmeet.user.persistence.repository.PasswordResetTokenRepository;
import cz.osu.sportmeet.user.persistence.repository.UserHistoryRepository;
import cz.osu.sportmeet.user.persistence.repository.UserRepository;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests that two concurrent consumers cannot both reset the same account.
 * Uses the existing H2 profile; PostgreSQL row-lock behavior additionally needs
 * verification in a Testcontainers-based CI environment.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@SpringBootTest
@ActiveProfiles("test")
class PasswordRecoveryConcurrencyTest
{
    @Autowired
    private PasswordResetFacade facade;

    @Autowired
    private UserRepository users;

    @Autowired
    private PasswordResetTokenRepository tokens;

    @Autowired
    private UserHistoryRepository history;

    @Autowired
    private PasswordEncoder encoder;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void simultaneousConsumptionAllowsAtMostOneSuccessfulReset() throws Exception
    {
        String login = "concurrent" + java.util.UUID.randomUUID().toString().replace("-", "");
        String rawToken = PasswordResetTokens.generate();
        Long userId = transactions.execute(_ ->
        {
            OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
            User user = users.saveAndFlush(User.create(login, "Concurrent", login + "@example.com",
                    encoder.encode("Original-123!"), now));
            tokens.saveAndFlush(PasswordResetToken.issue(user.getId(), PasswordResetTokens.digest(rawToken),
                    user.getCredentialsVersion(), now, now.plusMinutes(30)));

            return user.getId();
        });

        CountDownLatch start = new CountDownLatch(1);
        List<Boolean> results = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(2))
        {
            List<Future<Boolean>> futures = new ArrayList<>();
            for (int attempt = 0; attempt < 2; attempt++)
            {
                futures.add(executor.submit(() ->
                {
                    start.await();
                    try
                    {
                        facade.reset(rawToken, "NewPassword-456!", "NewPassword-456!");

                        return true;
                    } catch (RuntimeException exception)
                    {
                        return false;
                    }
                }));
            }
            start.countDown();
            for (Future<Boolean> future : futures)
            {
                results.add(future.get());
            }
        }

        assertThat(results).containsExactlyInAnyOrder(true, false);
        var account = users.findById(userId).orElseThrow();
        assertThat(account.getCredentialsVersion()).isEqualTo(1);
        assertThat(encoder.matches("NewPassword-456!", account.getPasswordHash())).isTrue();
        assertThat(history.findByUserId(userId, PageRequest.of(0, 20)).getContent())
                .filteredOn(item -> item.getAttributeName() == UserHistoryAttribute.PASSWORD_RESET)
                .hasSize(1);
    }
}
