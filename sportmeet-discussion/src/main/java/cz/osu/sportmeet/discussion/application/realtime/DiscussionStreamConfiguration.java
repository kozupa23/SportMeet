package cz.osu.sportmeet.discussion.application.realtime;

import org.jspecify.annotations.NullMarked;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * Threads that deliver new comments, so that the author of a comment never waits for its readers. Checking access
 * and writing to the network are separated, because each is limited by something else.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@Configuration
@EnableScheduling
public class DiscussionStreamConfiguration
{
    private static final int ACCESS_CHECK_THREADS = 4;
    private static final int ACCESS_CHECK_QUEUE = 1_000;

    /**
     * Checks access of the readers. Every check needs a database connection, so only a few may run at once and leave
     * the rest of the pool to ordinary requests. When the queue is full, the task is rejected and the stream ended.
     *
     * @return bounded executor
     * @author Radek Smiga
     * @since 0.1.0
     */
    @Bean("discussionStreamAccessExecutor")
    Executor discussionStreamAccessExecutor()
    {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(ACCESS_CHECK_THREADS);
        executor.setMaxPoolSize(ACCESS_CHECK_THREADS);
        executor.setQueueCapacity(ACCESS_CHECK_QUEUE);
        executor.setThreadNamePrefix("sportmeet-stream-access-");

        return executor;
    }

    /**
     * Writes to the connections. A write to a client that stopped reading blocks until it times out, so every write
     * has its own virtual thread and a stuck client delays nobody else.
     *
     * @return executor starting a virtual thread for every task
     * @author Radek Smiga
     * @since 0.1.0
     */
    @Bean("discussionStreamWriteExecutor")
    Executor discussionStreamWriteExecutor()
    {
        SimpleAsyncTaskExecutor executor = new SimpleAsyncTaskExecutor("sportmeet-stream-write-");
        executor.setVirtualThreads(true);

        return executor;
    }
}
