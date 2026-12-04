package com.ftthplanner.project;

import com.ftthplanner.audit.AuditAction;
import com.ftthplanner.audit.AuditEntry;
import com.ftthplanner.audit.AuditService;
import com.ftthplanner.auth.AuthUser;
import com.ftthplanner.common.error.BadRequestException;
import com.ftthplanner.common.error.ConflictException;
import com.ftthplanner.common.error.ForbiddenException;
import com.ftthplanner.common.error.NotFoundException;
import com.ftthplanner.common.geo.GeoJson;
import com.ftthplanner.common.web.PageResponse;
import com.ftthplanner.project.dto.ProjectRequest;
import com.ftthplanner.project.dto.ProjectResponse;
import com.ftthplanner.project.dto.UserRef;
import com.ftthplanner.survey.SurveyFiles;
import com.ftthplanner.user.RoleName;
import com.ftthplanner.user.User;
import com.ftthplanner.user.UserRepository;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import org.locationtech.jts.geom.Polygon;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Project CRUD, always scoped to the caller's organization. */
@Service
public class ProjectService {

    private static final EnumSet<RoleName> OWNER_ROLES = EnumSet.of(RoleName.ADMIN, RoleName.PLANNER);

    private final ProjectRepository projects;
    private final UserRepository users;
    private final ProjectMapper mapper;
    private final AuditService audit;
    private final SurveyFiles surveyFiles;

    public ProjectService(ProjectRepository projects, UserRepository users, ProjectMapper mapper, AuditService audit,
            SurveyFiles surveyFiles) {
        this.projects = projects;
        this.users = users;
        this.mapper = mapper;
        this.audit = audit;
        this.surveyFiles = surveyFiles;
    }

    @Transactional(readOnly = true)
    public PageResponse<ProjectResponse> list(AuthUser user, String q, ProjectStatus status, Pageable pageable) {
        var spec = ProjectRepository.Specs.inOrganization(user.organizationId())
                .and(ProjectRepository.Specs.matches(q))
                .and(ProjectRepository.Specs.hasStatus(status));
        return PageResponse.of(projects.findAll(spec, pageable), p -> toResponse(user, p));
    }

    @Transactional(readOnly = true)
    public ProjectResponse get(AuthUser user, UUID id) {
        return toResponse(user, load(user, id));
    }

    @Transactional
    public ProjectResponse create(AuthUser user, ProjectRequest req) {
        if (!ProjectPermissions.canCreate(user)) {
            throw new ForbiddenException("Only administrators and planners can create projects.");
        }
        Project p = new Project(user.organizationId());
        apply(user, p, req, req.ownerId() != null ? req.ownerId() : user.id());
        projects.saveAndFlush(p);
        audit.record(entry(AuditAction.CREATE, user, p, "Created project " + p.getName()));
        return toResponse(user, p);
    }

    @Transactional
    public ProjectResponse update(AuthUser user, UUID id, ProjectRequest req) {
        if (!ProjectPermissions.canEdit(user)) {
            throw new ForbiddenException("Only administrators and planners can edit projects.");
        }
        if (req.version() == null) {
            throw new BadRequestException("version is required when updating a project");
        }
        Project p = load(user, id);
        if (p.getVersion() != req.version()) {
            throw new ConflictException("This project was changed by someone else. Reload and try again.");
        }
        apply(user, p, req, req.ownerId());
        projects.saveAndFlush(p);   // flush so the response carries the new version
        audit.record(entry(AuditAction.UPDATE, user, p, "Updated project " + p.getName()));
        return toResponse(user, p);
    }

    @Transactional
    public void delete(AuthUser user, UUID id) {
        Project p = load(user, id);
        if (!ProjectPermissions.canDelete(user, p)) {
            throw new ForbiddenException("Only administrators or the project's owner can delete it.");
        }
        audit.record(entry(AuditAction.DELETE, user, p, "Deleted project " + p.getName()));
        surveyFiles.deleteProjectAfterCommit(p.getId()); // survey photos on disk
        projects.delete(p);
    }

    /** Users who may own projects: enabled ADMINs and PLANNERs of the caller's organization. */
    @Transactional(readOnly = true)
    public List<UserRef> ownerCandidates(AuthUser user) {
        return users.findEnabledWithAnyRole(user.organizationId(), OWNER_ROLES).stream()
                .map(u -> new UserRef(u.getId(), u.getFullName()))
                .toList();
    }

    // ------------------------------------------------------------------ helpers

    private Project load(AuthUser user, UUID id) {
        return projects.findByIdAndOrganizationId(id, user.organizationId())
                .orElseThrow(() -> new NotFoundException("Project", id));
    }

    private void apply(AuthUser user, Project p, ProjectRequest req, UUID ownerId) {
        p.setCode(blankToNull(req.code()));
        p.setName(req.name().trim());
        p.setAreaName(blankToNull(req.areaName()));
        p.setDescription(blankToNull(req.description()));
        if (req.status() != null) {
            p.setStatus(req.status());
        }
        p.setOwner(ownerId == null ? null : resolveOwner(user, ownerId));
        p.setBoundary(req.boundary() == null || req.boundary().isNull()
                ? null
                : GeoJson.read(req.boundary(), Polygon.class, "boundary"));
    }

    private User resolveOwner(AuthUser user, UUID ownerId) {
        User owner = users.findByIdAndOrganizationId(ownerId, user.organizationId())
                .orElseThrow(() -> new BadRequestException("Owner must be a member of your organization."));
        if (!owner.isEnabled() || owner.roleNames().stream().noneMatch(OWNER_ROLES::contains)) {
            throw new BadRequestException("Owner must be an active administrator or planner.");
        }
        return owner;
    }

    private ProjectResponse toResponse(AuthUser user, Project p) {
        return mapper.toResponse(p, ProjectPermissions.canEdit(user), ProjectPermissions.canDelete(user, p));
    }

    private static AuditEntry entry(AuditAction action, AuthUser user, Project p, String summary) {
        return new AuditEntry(action, "PROJECT", p.getId(), user.organizationId(), user.id(), user.email(),
                p.getId(), summary, null);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
