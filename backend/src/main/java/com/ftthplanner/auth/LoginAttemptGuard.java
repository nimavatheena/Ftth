package com.ftthplanner.auth;

import com.ftthplanner.common.error.TooManyRequestsException;
import com.ftthplanner.config.AppProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Throttles password guessing per account: after N failed logins within the window
 * (counted since the last successful login), further attempts get 429 until the window passes.
 * Uses audit_log as the counter, so it works across backend instances without extra infrastructure.
 */
@Component
class LoginAttemptGuard {

    private static final String COUNT_RECENT_FAILURES = """
            SELECT count(*) FROM audit_log
            WHERE user_email = ? AND action = 'LOGIN_FAILED'
              AND created_at > greatest(
                    now() - make_interval(secs => ?),
                    coalesce((SELECT max(created_at) FROM audit_log WHERE user_email = ? AND action = 'LOGIN'),
                             '-infinity'::timestamptz))
            """;

    private final JdbcTemplate jdbc;
    private final AppProperties.Auth config;

    LoginAttemptGuard(JdbcTemplate jdbc, AppProperties props) {
        this.jdbc = jdbc;
        this.config = props.auth();
    }

    void checkAllowed(String email) {
        Integer failures = jdbc.queryForObject(COUNT_RECENT_FAILURES, Integer.class,
                email, (double) config.lockoutWindow().toSeconds(), email);
        if (failures != null && failures >= config.maxFailedLogins()) {
            throw new TooManyRequestsException(
                    "Too many failed sign-in attempts. Try again in " + config.lockoutWindow().toMinutes() + " minutes.");
        }
    }
}
