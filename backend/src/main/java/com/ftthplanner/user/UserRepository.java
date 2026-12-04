package com.ftthplanner.user;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    Optional<User> findByIdAndOrganizationId(UUID id, UUID organizationId);

    @Query("""
            select distinct u from User u join u.roles r
            where u.organization.id = :orgId and u.enabled = true and r.name in :roles
            order by u.fullName
            """)
    List<User> findEnabledWithAnyRole(@Param("orgId") UUID organizationId, @Param("roles") Collection<RoleName> roles);

    /** {@code q} must be non-null; pass "" to match everything. Email is stored lower-case. */
    @Query("""
            select u from User u
            where u.organization.id = :orgId
              and (lower(u.fullName) like concat('%', :q, '%') or u.email like concat('%', :q, '%'))
            """)
    Page<User> search(@Param("orgId") UUID organizationId, @Param("q") String lowerCaseQuery, Pageable pageable);
}
