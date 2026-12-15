package cz.osu.sportmeet.config.mail;

import org.jspecify.annotations.NullMarked;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Bounded asynchronous delivery after database commit. No additional broker is required
 * for the MVP; durable retries would require a transactional outbox.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@Configuration
@EnableAsync
public class PasswordResetEmailConfiguration
{
    /**
     * Provides a bounded executor so SMTP latency does not reveal account existence.
     * Rejected messages are dropped rather than surfacing as account-dependent HTTP errors.
     *
     * @return configured email delivery executor
     */
    @Bean("passwordResetEmailExecutor")
    Executor passwordResetEmailExecutor()
    {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("sportmeet-reset-email-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.DiscardPolicy());
        executor.initialize();

        return executor;
    }
}
