package cz.osu.sportmeet.api.password;

import com.google.common.base.Preconditions;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import org.jspecify.annotations.NullMarked;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Bounded in-memory abuse control for the two public recovery endpoints.
 * IP addresses are taken from the servlet connection, never untrusted forwarding headers.
 * Distributed deployments must replace this with a shared limiter.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@NullMarked
@Component
public final class PasswordResetRateLimiter
{
    private static final Duration REQUEST_WINDOW = Duration.ofHours(1);
    private static final Duration COMPLETE_WINDOW = Duration.ofMinutes(5);

    private final Cache<String, Window> windows = CacheBuilder.newBuilder()
            .maximumSize(20_000).expireAfterWrite(Duration.ofHours(1)).build();

    /**
     * Enforces 10 initiation requests per IP address per hour.
     *
     * @param remoteAddress trusted connection address
     * @return true if the caller may proceed
     */
    public boolean allowRequestIp(String remoteAddress)
    {
        return allow("request-ip:" + normalizedAddress(remoteAddress), 10, REQUEST_WINDOW);
    }

    /**
     * Enforces three initiation requests per normalized email per hour.
     * The caller must respond identically when this limit is reached.
     *
     * @param email normalized email address
     * @return true if an email may be issued
     */
    public boolean allowRequestEmail(String email)
    {
        Preconditions.checkNotNull(email, "email must not be null");
        return allow("request-email:" + sha256(email.strip().toLowerCase(Locale.ROOT)), 3, REQUEST_WINDOW);
    }

    /**
     * Enforces 10 attempted completions per IP address per five minutes.
     *
     * @param remoteAddress trusted connection address
     * @return true if the attempt may proceed
     */
    public boolean allowCompletionIp(String remoteAddress)
    {
        return allow("complete-ip:" + normalizedAddress(remoteAddress), 10, COMPLETE_WINDOW);
    }

    private boolean allow(String key, int limit, Duration period)
    {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Window window = windows.asMap().computeIfAbsent(key, _ -> new Window(now));

        return window.take(limit, period, now);
    }

    private static String normalizedAddress(String address)
    {
        return sha256(Preconditions.checkNotNull(address, "remote address must not be null"));
    }

    private static String sha256(String value)
    {
        try
        {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception)
        {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static final class Window
    {
        private int count;
        private OffsetDateTime started;

        private Window(OffsetDateTime started)
        {
            this.started = started;
        }

        private synchronized boolean take(int limit, Duration period, OffsetDateTime now)
        {
            if (!now.isBefore(started.plus(period)))
            {
                started = now;
                count = 0;
            }
            if (count >= limit)
            {
                return false;
            }
            count++;

            return true;
        }
    }
}
