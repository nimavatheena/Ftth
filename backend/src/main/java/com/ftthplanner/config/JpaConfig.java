package com.ftthplanner.config;

import com.ftthplanner.auth.AuthUser;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.core.context.SecurityContextHolder;

/** Kept out of the main class so @WebMvcTest slices don't try to start JPA. */
@Configuration
@EnableJpaAuditing(auditorAwareRef = "currentUserAuditor")
@EnableScheduling
public class JpaConfig {

    /** created_by / updated_by = the signed-in user's id; empty for anonymous calls (e.g. register). */
    @Bean
    AuditorAware<UUID> currentUserAuditor() {
        return () -> Optional.ofNullable(SecurityContextHolder.getContext().getAuthentication())
                .map(a -> a.getPrincipal())
                .filter(AuthUser.class::isInstance)
                .map(p -> ((AuthUser) p).id());
    }
}
