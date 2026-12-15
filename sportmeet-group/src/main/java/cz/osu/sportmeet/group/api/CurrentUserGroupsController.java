package cz.osu.sportmeet.group.api;

import com.google.common.base.Preconditions;
import cz.osu.sportmeet.common.api.PageResponse;
import cz.osu.sportmeet.group.api.dto.MyGroupResponse;
import cz.osu.sportmeet.group.application.GroupFacade;
import org.jspecify.annotations.NullMarked;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

/**
 * Lists the groups of the signed-in user.
 * The endpoint lives under {@code /api/v1/users/me}, yet it belongs to the group module: the data (groups and
 * memberships) is owned here, and the architecture tests guard packages, not URLs.
 *
 * @author Radek Smiga
 * @since 0.1.0
 */
@NullMarked
@RestController
@RequestMapping("/api/v1/users/me/groups")
public final class CurrentUserGroupsController
{
    private final GroupFacade groupFacade;

    /**
     * Initializes the controller with the group facade.
     *
     * @param groupFacade application contract for group operations
     */
    public CurrentUserGroupsController(GroupFacade groupFacade)
    {
        this.groupFacade = Preconditions.checkNotNull(groupFacade, "groupFacade must not be null");
    }

    /**
     * Returns a page of the signed-in user's groups (active membership in a valid group), ordered by name.
     *
     * @param principal signed-in user
     * @param page      zero-based page index
     * @param size      page size, 1 to 100
     * @return HTTP 200 response containing the page
     */
    @GetMapping
    public ResponseEntity<PageResponse<MyGroupResponse>> listMyGroups(Principal principal,
                                                                      @RequestParam(defaultValue = "0") int page,
                                                                      @RequestParam(defaultValue = "20") int size)
    {
        return ResponseEntity.ok(PageResponse.from(
                groupFacade.listMyGroups(principal.getName(), page, size), GroupApiMapper::toResponse));
    }
}
