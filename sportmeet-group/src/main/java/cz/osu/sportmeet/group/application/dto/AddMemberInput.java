package cz.osu.sportmeet.group.application.dto;

import com.google.common.base.Preconditions;
import org.jspecify.annotations.NullMarked;

/**
 * Carries the identification of a user to be added to a group into the group application layer.
 *
 * @param login login of the user to add
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
public record AddMemberInput(String login)
{
    /**
     * Validates that the login is present.
     *
     * @param login login of the user to add
     */
    public AddMemberInput
    {
        Preconditions.checkNotNull(login, "login must not be null");
    }
}
