package cz.osu.sportmeet.config;

import cz.osu.sportmeet.user.api.authentication.UserCredentials;
import lombok.Getter;
import org.jspecify.annotations.NullMarked;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

import java.io.Serial;
import java.util.List;

/**
 * Session principal holding the credential revision captured at authentication.
 * The revision is rechecked on protected requests to revoke sessions after recovery.
 *
 * @author Pavel Kozumplik
 * @since 0.1.0
 */
@Getter
@NullMarked
public final class SportMeetPrincipal extends User
{
    @Serial
    private static final long serialVersionUID = 1L;

    private final long credentialsVersion;

    /**
     * Creates a principal from the user-module authentication contract.
     *
     * @param credentials credential data for the login attempt
     */
    public SportMeetPrincipal(UserCredentials credentials)
    {
        super(credentials.login(), credentials.passwordHash(), credentials.enabled(), true, true, true,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));
        credentialsVersion = credentials.credentialsVersion();
    }

}
