package com.ftthplanner.user;

import com.ftthplanner.auth.AuthUser;
import com.ftthplanner.common.web.PageResponse;
import com.ftthplanner.common.web.SortGuard;
import java.util.Set;
import com.ftthplanner.user.dto.UpdateUserRequest;
import com.ftthplanner.user.dto.UserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Users", description = "User administration within the admin's organization")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    @Operation(summary = "List users of my organization (q filters by name or email)")
    public PageResponse<UserResponse> list(
            @AuthenticationPrincipal AuthUser admin,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20, sort = "fullName", direction = Sort.Direction.ASC) Pageable pageable) {
        return userService.list(admin, q, SortGuard.allow(pageable, Set.of("fullName", "email", "createdAt", "lastLoginAt", "enabled")));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Enable/disable a user or replace their roles")
    public UserResponse update(
            @AuthenticationPrincipal AuthUser admin,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateUserRequest req) {
        return userService.update(admin, id, req);
    }
}
