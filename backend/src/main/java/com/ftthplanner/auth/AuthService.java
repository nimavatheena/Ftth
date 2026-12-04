package com.ftthplanner.auth;

import com.ftthplanner.audit.AuditAction;
import com.ftthplanner.audit.AuditEntry;
import com.ftthplanner.audit.AuditService;
import com.ftthplanner.auth.dto.AuthResponse;
import com.ftthplanner.auth.dto.LoginRequest;
import com.ftthplanner.auth.dto.RegisterRequest;
import com.ftthplanner.auth.dto.RegisterResponse;
import com.ftthplanner.common.error.ApiException;
import com.ftthplanner.common.error.BadRequestException;
import com.ftthplanner.common.error.ConflictException;
import com.ftthplanner.common.error.ForbiddenException;
import com.ftthplanner.common.error.NotFoundException;
import com.ftthplanner.common.error.UnauthorizedException;
import com.ftthplanner.config.AppProperties;
import com.ftthplanner.organization.Organization;
import com.ftthplanner.organization.OrganizationRepository;
import com.ftthplanner.user.RoleName;
import com.ftthplanner.user.RoleRepository;
import com.ftthplanner.user.User;
import com.ftthplanner.user.UserMapper;
import com.ftthplanner.user.UserRepository;
import com.ftthplanner.user.dto.UserResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    /**
     * Two tabs refreshing with the same token at the same moment is normal, not theft.
     * Within this window a just-rotated token is rejected without revoking the whole session.
     */
    private static final Duration ROTATION_GRACE = Duration.ofSeconds(30);

    private static final String INVALID_CREDENTIALS = "Invalid email or password.";
    private static final String SESSION_EXPIRED = "Your session has expired. Please sign in again.";

    private final UserRepository users;
    private final OrganizationRepository organizations;
    private final RoleRepository roles;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginAttemptGuard loginGuard;
    private final AuditService audit;
    private final UserMapper userMapper;
    private final AppProperties.Jwt jwtProps;
    private final Clock clock;
    /** Compared against when the email is unknown, so response time doesn't reveal which emails exist. */
    private final String dummyPasswordHash;

    @Autowired
    public AuthService(UserRepository users, OrganizationRepository organizations, RoleRepository roles,
            RefreshTokenRepository refreshTokens, PasswordEncoder passwordEncoder, JwtService jwtService,
            LoginAttemptGuard loginGuard, AuditService audit, UserMapper userMapper, AppProperties props) {
        this(users, organizations, roles, refreshTokens, passwordEncoder, jwtService, loginGuard, audit,
                userMapper, props, Clock.systemUTC());
    }

    AuthService(UserRepository users, OrganizationRepository organizations, RoleRepository roles,
            RefreshTokenRepository refreshTokens, PasswordEncoder passwordEncoder, JwtService jwtService,
            LoginAttemptGuard loginGuard, AuditService audit, UserMapper userMapper, AppProperties props,
            Clock clock) {
        this.users = users;
        this.organizations = organizations;
        this.roles = roles;
        this.refreshTokens = refreshTokens;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.loginGuard = loginGuard;
        this.audit = audit;
        this.userMapper = userMapper;
        this.jwtProps = props.jwt();
        // PostgreSQL stores microseconds; truncating here keeps an expiry identical before and after a
        // round trip through the database (Windows clocks tick in 100 ns).
        this.clock = Clock.tick(clock, Duration.ofNanos(1_000));
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    // ------------------------------------------------------------------ register

    /**
     * New organization: the user becomes its ADMIN and is signed in immediately.
     * Existing organization: the user is created disabled with VIEWER, pending admin approval —
     * otherwise anyone could join any organization just by typing its name.
     */
    @Transactional
    public RegisterResponse register(RegisterRequest req, ClientInfo client) {
        String email = normalizeEmail(req.email());
        if (req.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BadRequestException("Password is too long.");
        }
        if (users.existsByEmail(email)) {
            throw new ConflictException("An account with this email already exists.");
        }

        String orgName = req.organization().trim();
        Optional<Organization> existing = organizations.findByNameIgnoreCase(orgName);
        boolean newOrganization = existing.isEmpty();
        Organization org = existing.orElseGet(() -> organizations.saveAndFlush(new Organization(orgName)));

        User user = new User(org, req.fullName().trim(), email, passwordEncoder.encode(req.password()),
                newOrganization);
        user.replaceRoles(roles.findByNameIn(Set.of(newOrganization ? RoleName.ADMIN : RoleName.VIEWER)));
        // Flush before auditing: the audit row is written with plain JDBC and references these rows by FK.
        users.saveAndFlush(user);

        audit.record(new AuditEntry(AuditAction.REGISTER, "USER", user.getId(), org.getId(), user.getId(), email,
                null, newOrganization ? "Created organization " + org.getName() : "Requested to join " + org.getName(),
                client.ipAddress()));

        if (!newOrganization) {
            return RegisterResponse.pending(org.getName());
        }
        user.setLastLoginAt(clock.instant());
        return RegisterResponse.active(issueSession(user, false, client));
    }

    // ------------------------------------------------------------------ login

    @Transactional
    public AuthResponse login(LoginRequest req, ClientInfo client) {
        String email = normalizeEmail(req.email());
        loginGuard.checkAllowed(email);

        User user = users.findByEmail(email).orElse(null);
        if (user == null) {
            passwordEncoder.matches(req.password(), dummyPasswordHash);
            throw failLogin(email, null, null, client);
        }
        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw failLogin(email, user.getId(), user.getOrganization().getId(), client);
        }
        if (!user.isEnabled()) {
            // Only revealed after a correct password, so it doesn't leak account existence.
            throw new ForbiddenException("Your account is awaiting approval by an administrator of "
                    + user.getOrganization().getName() + ".");
        }

        user.setLastLoginAt(clock.instant());
        audit.record(new AuditEntry(AuditAction.LOGIN, "USER", user.getId(), user.getOrganization().getId(),
                user.getId(), email, null, null, client.ipAddress()));
        return issueSession(user, req.rememberMe(), client);
    }

    private UnauthorizedException failLogin(String email, UUID userId, UUID orgId, ClientInfo client) {
        audit.recordIndependently(new AuditEntry(AuditAction.LOGIN_FAILED, "USER", userId, orgId, userId, email,
                null, null, client.ipAddress()));
        return new UnauthorizedException(INVALID_CREDENTIALS);
    }

    // ------------------------------------------------------------------ refresh / logout

    /**
     * Rotates the refresh token: the presented token is revoked and a new one issued with the
     * same absolute expiry (sessions can't be extended forever). Presenting an already-rotated
     * token outside the grace window is treated as theft and ends every session of that user.
     * noRollbackFor: the theft response (revoking all tokens) must commit even though we throw.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public AuthResponse refresh(String rawToken, ClientInfo client) {
        Instant now = clock.instant();
        RefreshToken current = refreshTokens.findByTokenHash(TokenGenerator.sha256(rawToken))
                .orElseThrow(() -> new UnauthorizedException(SESSION_EXPIRED));
        User user = current.getUser();

        if (current.isRevoked()) {
            if (current.getRevokedAt().plus(ROTATION_GRACE).isBefore(now)) {
                int revoked = refreshTokens.revokeAllForUser(user.getId(), now);
                log.warn("Refresh token reuse detected for user {}; revoked {} active session(s)",
                        user.getId(), revoked);
            }
            throw new UnauthorizedException(SESSION_EXPIRED);
        }
        if (current.isExpired(now) || !user.isEnabled()) {
            current.revoke(now, null);
            throw new UnauthorizedException(SESSION_EXPIRED);
        }

        String newRaw = TokenGenerator.newToken();
        RefreshToken next = refreshTokens.save(new RefreshToken(user, TokenGenerator.sha256(newRaw),
                current.getExpiresAt(), client.userAgent(), now));
        current.revoke(now, next.getId());
        return buildResponse(user, newRaw, next.getExpiresAt());
    }

    /** Idempotent: unknown or already-revoked tokens are ignored. */
    @Transactional
    public void logout(String rawToken, ClientInfo client) {
        refreshTokens.findByTokenHash(TokenGenerator.sha256(rawToken))
                .filter(t -> !t.isRevoked())
                .ifPresent(t -> {
                    t.revoke(clock.instant(), null);
                    User u = t.getUser();
                    audit.record(new AuditEntry(AuditAction.LOGOUT, "USER", u.getId(), u.getOrganization().getId(),
                            u.getId(), u.getEmail(), null, null, client.ipAddress()));
                });
    }

    @Transactional(readOnly = true)
    public UserResponse me(AuthUser principal) {
        return users.findById(principal.id())
                .map(userMapper::toResponse)
                .orElseThrow(() -> new NotFoundException("User", principal.id()));
    }

    // ------------------------------------------------------------------ helpers

    private AuthResponse issueSession(User user, boolean rememberMe, ClientInfo client) {
        Instant now = clock.instant();
        Duration ttl = rememberMe ? jwtProps.refreshTokenTtlRememberMe() : jwtProps.refreshTokenTtl();
        String raw = TokenGenerator.newToken();
        RefreshToken token = refreshTokens.save(
                new RefreshToken(user, TokenGenerator.sha256(raw), now.plus(ttl), client.userAgent(), now));
        return buildResponse(user, raw, token.getExpiresAt());
    }

    private AuthResponse buildResponse(User user, String rawRefreshToken, Instant refreshExpiresAt) {
        return new AuthResponse(
                jwtService.createAccessToken(AuthUser.from(user)),
                rawRefreshToken,
                "Bearer",
                jwtService.accessTokenTtlSeconds(),
                refreshExpiresAt,
                userMapper.toResponse(user));
    }

    static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
