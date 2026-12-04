package com.ftthplanner.project;

import com.ftthplanner.auth.AuthUser;
import com.ftthplanner.common.web.PageResponse;
import com.ftthplanner.common.web.SortGuard;
import java.util.Set;
import com.ftthplanner.project.dto.ProjectRequest;
import com.ftthplanner.project.dto.ProjectResponse;
import com.ftthplanner.project.dto.UserRef;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/projects")
@Tag(name = "Projects")
public class ProjectController {

    private final ProjectService service;

    public ProjectController(ProjectService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "List projects (q matches name, code or area; optional status filter)")
    public PageResponse<ProjectResponse> list(
            @AuthenticationPrincipal AuthUser user,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) ProjectStatus status,
            @PageableDefault(size = 20, sort = "updatedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return service.list(user, q, status, SortGuard.allow(pageable, Set.of("name", "code", "areaName", "status", "createdAt", "updatedAt")));
    }

    @GetMapping("/{id}")
    public ProjectResponse get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.get(user, id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','PLANNER')")
    @Operation(summary = "Create a project (ADMIN, PLANNER)")
    public ResponseEntity<ProjectResponse> create(
            @AuthenticationPrincipal AuthUser user, @Valid @RequestBody ProjectRequest req) {
        ProjectResponse created = service.create(user, req);
        return ResponseEntity.created(URI.create("/api/v1/projects/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','PLANNER')")
    @Operation(summary = "Update a project (ADMIN, PLANNER). Send the current version; 409 if it changed")
    public ProjectResponse update(
            @AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @Valid @RequestBody ProjectRequest req) {
        return service.update(user, id, req);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','PLANNER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a project and its whole network design (ADMIN, or the owning PLANNER)")
    public void delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        service.delete(user, id);
    }

    @GetMapping("/owner-candidates")
    @PreAuthorize("hasAnyRole('ADMIN','PLANNER')")
    @Operation(summary = "Users who can own a project")
    public List<UserRef> ownerCandidates(@AuthenticationPrincipal AuthUser user) {
        return service.ownerCandidates(user);
    }
}
