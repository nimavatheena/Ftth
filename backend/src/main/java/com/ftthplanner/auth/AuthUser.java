package com.ftthplanner.auth;

import com.ftthplanner.user.RoleName;
import com.ftthplanner.user.User;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * The authenticated principal, rebuilt from the access token on every request (no DB hit).
 * Inject into controllers with {@code @AuthenticationPrincipal AuthUser user}.
 */
public record AuthUser(UUID id, String email, UUID organizationId, Set<RoleName> roles) {

    public static AuthUser from(User user) {
        return new AuthUser(user.getId(), user.getEmail(), user.getOrganization().getId(), user.roleNames());
    }

    public List<GrantedAuthority> authorities() {
        return roles.stream().<GrantedAuthority>map(r -> new SimpleGrantedAuthority(r.authority())).toList();
    }

    public boolean hasRole(RoleName role) {
        return roles.contains(role);
    }
}
