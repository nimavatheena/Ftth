package com.ftthplanner.user;

import com.ftthplanner.audit.AuditAction;
import com.ftthplanner.audit.AuditEntry;
import com.ftthplanner.audit.AuditService;
import com.ftthplanner.auth.AuthUser;
import com.ftthplanner.auth.RefreshTokenRepository;
import com.ftthplanner.common.error.BadRequestException;
import com.ftthplanner.common.error.NotFoundException;
import com.ftthplanner.common.web.PageResponse;
import com.ftthplanner.user.dto.UpdateUserRequest;
import com.ftthplanner.user.dto.UserResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Organization-scoped user administration. Callers are ADMINs (enforced in the controller). */
@Service
public class UserService {

    private final UserRepository users;
    private final RoleRepository roles;
    private final RefreshTokenRepository refreshTokens;
    private final UserMapper mapper;
    private final AuditService audit;

    public UserService(UserRepository users, RoleRepository roles, RefreshTokenRepository refreshTokens,
            UserMapper mapper, AuditService audit) {
        this.users = users;
        this.roles = roles;
        this.refreshTokens = refreshTokens;
        this.mapper = mapper;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> list(AuthUser admin, String query, Pageable pageable) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return PageResponse.of(users.search(admin.organizationId(), q, pageable), mapper::toResponse);
    }

    @Transactional
    public UserResponse update(AuthUser admin, UUID userId, UpdateUserRequest req) {
        // Scoped lookup: users of other organizations are indistinguishable from non-existent ones.
        User user = users.findByIdAndOrganizationId(userId, admin.organizationId())
                .orElseThrow(() -> new NotFoundException("User", userId));
        boolean self = user.getId().equals(admin.id());
        List<String> changes = new ArrayList<>();

        if (req.enabled() != null && req.enabled() != user.isEnabled()) {
            if (self && !req.enabled()) {
                throw new BadRequestException("You cannot disable your own account.");
            }
            user.setEnabled(req.enabled());
            changes.add(req.enabled() ? "enabled" : "disabled");
        }

        boolean rolesChanged = req.roles() != null && !req.roles().equals(user.roleNames());
        if (rolesChanged) {
            if (self && !req.roles().contains(RoleName.ADMIN)) {
                throw new BadRequestException("You cannot remove your own ADMIN role.");
            }
            user.replaceRoles(roles.findByNameIn(req.roles()));
            changes.add("roles=" + req.roles());
        }

        if (!user.isEnabled() || rolesChanged) {
            // Disabled users lose their sessions now; role changes take effect at the next sign-in
            // rather than lingering until refresh tokens expire.
            refreshTokens.revokeAllForUser(user.getId(), Instant.now());
        }

        if (!changes.isEmpty()) {
            audit.record(new AuditEntry(AuditAction.UPDATE, "USER", user.getId(), admin.organizationId(),
                    admin.id(), admin.email(), null, user.getEmail() + ": " + String.join(", ", changes), null));
        }
        return mapper.toResponse(user);
    }
}
