package com.ftthplanner.survey;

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
import com.ftthplanner.project.Project;
import com.ftthplanner.project.ProjectRepository;
import com.ftthplanner.project.dto.UserRef;
import com.ftthplanner.survey.SurveyWorkflow.Actor;
import com.ftthplanner.survey.domain.Survey;
import com.ftthplanner.survey.domain.SurveyAction;
import com.ftthplanner.survey.domain.SurveyStatus;
import com.ftthplanner.survey.dto.SurveyRequest;
import com.ftthplanner.survey.dto.SurveyResponse;
import com.ftthplanner.survey.dto.TransitionRequest;
import com.ftthplanner.user.RoleName;
import com.ftthplanner.user.User;
import com.ftthplanner.user.UserRepository;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.locationtech.jts.geom.Polygon;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Survey tasks: CRUD for planners, workflow for everyone involved. Always organization-scoped. */
@Service
public class SurveyService {

    /** Roles that may be assigned field work. */
    static final Set<RoleName> ASSIGNABLE = EnumSet.of(RoleName.SURVEYOR, RoleName.PLANNER, RoleName.ADMIN);
    private static final Set<SurveyStatus> OPEN =
            EnumSet.of(SurveyStatus.ASSIGNED, SurveyStatus.IN_PROGRESS, SurveyStatus.REJECTED);

    private final SurveyRepository surveys;
    private final SurveyPointRepository points;
    private final ProjectRepository projects;
    private final UserRepository users;
    private final AuditService audit;
    private final NamedParameterJdbcTemplate jdbc;
    private final SurveyFiles files;

    public SurveyService(SurveyRepository surveys, SurveyPointRepository points, ProjectRepository projects,
            UserRepository users, AuditService audit, NamedParameterJdbcTemplate jdbc, SurveyFiles files) {
        this.surveys = surveys;
        this.points = points;
        this.projects = projects;
        this.users = users;
        this.audit = audit;
        this.jdbc = jdbc;
        this.files = files;
    }

    // ------------------------------------------------------------------ queries

    @Transactional(readOnly = true)
    public PageResponse<SurveyResponse> list(AuthUser user, UUID projectId, SurveyStatus status, boolean mine,
            Pageable pageable) {
        Specification<Survey> spec = inOrganization(user.organizationId());
        if (projectId != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("projectId"), projectId));
        }
        if (status != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("status"), status));
        }
        if (mine) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("assignee").get("id"), user.id()));
        }
        Page<Survey> page = surveys.findAll(spec, pageable);
        List<UUID> ids = page.getContent().stream().map(Survey::getId).toList();
        Map<UUID, long[]> counts = counts(ids);
        Map<UUID, String> names = projectNames(page.getContent().stream().map(Survey::getProjectId).toList());
        return PageResponse.of(page, s -> toResponse(user, s, counts.getOrDefault(s.getId(), new long[2]),
                names.get(s.getProjectId())));
    }

    @Transactional(readOnly = true)
    public SurveyResponse get(AuthUser user, UUID id) {
        return toResponse(user, load(user, id));
    }

    @Transactional(readOnly = true)
    public List<UserRef> assigneeCandidates(AuthUser user) {
        return users.findEnabledWithAnyRole(user.organizationId(), ASSIGNABLE).stream()
                .map(u -> new UserRef(u.getId(), u.getFullName()))
                .toList();
    }

    // ------------------------------------------------------------------ commands

    @Transactional
    public SurveyResponse create(AuthUser user, UUID projectId, SurveyRequest req) {
        requirePlanner(user);
        if (!projects.existsByIdAndOrganizationId(projectId, user.organizationId())) {
            throw new NotFoundException("Project", projectId);
        }
        Survey s = new Survey(projectId);
        apply(user, s, req);
        surveys.saveAndFlush(s);
        audit.record(entry(AuditAction.CREATE, user, s, "Created survey " + s.getTitle()));
        return toResponse(user, s);
    }

    @Transactional
    public SurveyResponse update(AuthUser user, UUID id, SurveyRequest req) {
        requirePlanner(user);
        if (req.version() == null) {
            throw new BadRequestException("version is required when updating a survey");
        }
        Survey s = load(user, id);
        if (s.getVersion() != req.version()) {
            throw new ConflictException("This survey was changed by someone else. Reload and try again.");
        }
        if (s.getStatus() == SurveyStatus.APPROVED) {
            throw new ConflictException("Approved surveys are closed. Reopen it first.");
        }
        apply(user, s, req);
        surveys.saveAndFlush(s);
        audit.record(entry(AuditAction.UPDATE, user, s, "Updated survey " + s.getTitle()));
        return toResponse(user, s);
    }

    @Transactional
    public void delete(AuthUser user, UUID id) {
        requirePlanner(user);
        Survey s = load(user, id);
        audit.record(entry(AuditAction.DELETE, user, s, "Deleted survey " + s.getTitle()));
        surveys.delete(s); // points and photo rows cascade in the database
        files.deleteSurveyAfterCommit(s.getId());
    }

    @Transactional
    public SurveyResponse transition(AuthUser user, UUID id, TransitionRequest req) {
        Survey s = load(user, id);
        SurveyStatus from = s.getStatus();
        SurveyAction action = req.action();
        SurveyStatus to = SurveyWorkflow.target(from, action).orElseThrow(() -> new ConflictException(
                "Can't " + verb(action) + " a survey that is " + label(from) + "."));
        if (!SurveyWorkflow.mayPerform(from, action, actor(user, s))) {
            throw new ForbiddenException(switch (action) {
                case APPROVE, REJECT -> "Only an administrator or planner other than the assignee can review this survey.";
                default -> "Only the assigned surveyor can do this.";
            });
        }
        String comment = req.comment() == null || req.comment().isBlank() ? null : req.comment().trim();
        Instant now = Instant.now();
        switch (action) {
            case SUBMIT -> {
                if (points.countBySurveyId(s.getId()) == 0) {
                    throw new BadRequestException("Capture at least one point before submitting.");
                }
                s.setSubmittedAt(now);
            }
            case REJECT -> {
                if (comment == null) {
                    throw new BadRequestException("Say what needs to be fixed when rejecting a survey.");
                }
                review(s, user, comment, now);
            }
            case APPROVE -> review(s, user, comment, now);
            default -> { }
        }
        s.setStatus(to);
        surveys.saveAndFlush(s);
        audit.record(entry(AuditAction.STATUS_CHANGE, user, s,
                "Survey " + s.getTitle() + ": " + label(from) + " → " + label(to)));
        return toResponse(user, s);
    }

    // ------------------------------------------------------------------ used by the point service

    Survey load(AuthUser user, UUID id) {
        return surveys.findInOrganization(id, user.organizationId())
                .orElseThrow(() -> new NotFoundException("Survey", id));
    }

    static Actor actor(AuthUser user, Survey s) {
        boolean admin = user.hasRole(RoleName.ADMIN);
        return new Actor(s.isAssignedTo(user.id()), admin || user.hasRole(RoleName.PLANNER), admin);
    }

    /** Field work (capturing, editing points) is for the assignee or an admin while the survey is open. */
    static boolean canCapture(AuthUser user, Survey s) {
        Actor a = actor(user, s);
        return (a.isAssignee() || a.isAdmin()) && SurveyWorkflow.isCapturable(s.getStatus());
    }

    /** Capturing in ASSIGNED / REJECTED implicitly starts / reopens the survey. */
    void markInProgress(AuthUser user, Survey s) {
        if (s.getStatus() == SurveyStatus.IN_PROGRESS) {
            return;
        }
        SurveyStatus from = s.getStatus();
        s.setStatus(SurveyStatus.IN_PROGRESS);
        audit.record(entry(AuditAction.STATUS_CHANGE, user, s,
                "Survey " + s.getTitle() + ": " + label(from) + " → " + label(SurveyStatus.IN_PROGRESS)));
    }

    // ------------------------------------------------------------------ helpers

    private void apply(AuthUser user, Survey s, SurveyRequest req) {
        s.setTitle(req.title().trim());
        s.setDescription(req.description() == null || req.description().isBlank() ? null : req.description().trim());
        s.setDueDate(req.dueDate());
        s.setAssignee(req.assigneeId() == null ? null : resolveAssignee(user, req.assigneeId()));
        s.setArea(req.area() == null || req.area().isNull() ? null : GeoJson.read(req.area(), Polygon.class, "area"));
    }

    private User resolveAssignee(AuthUser user, UUID id) {
        User u = users.findByIdAndOrganizationId(id, user.organizationId())
                .orElseThrow(() -> new BadRequestException("Assignee must be a member of your organization."));
        if (!u.isEnabled() || u.roleNames().stream().noneMatch(ASSIGNABLE::contains)) {
            throw new BadRequestException("Assignee must be an active surveyor, planner or administrator.");
        }
        return u;
    }

    private void review(Survey s, AuthUser user, String comment, Instant now) {
        s.setReviewer(users.getReferenceById(user.id()));
        s.setReviewedAt(now);
        s.setReviewComment(comment);
    }

    private static void requirePlanner(AuthUser user) {
        if (!user.hasRole(RoleName.ADMIN) && !user.hasRole(RoleName.PLANNER)) {
            throw new ForbiddenException("Only administrators and planners can manage survey tasks.");
        }
    }

    private SurveyResponse toResponse(AuthUser user, Survey s) {
        long[] c = counts(List.of(s.getId())).getOrDefault(s.getId(), new long[2]);
        String name = projects.findById(s.getProjectId()).map(Project::getName).orElse(null);
        return toResponse(user, s, c, name);
    }

    private SurveyResponse toResponse(AuthUser user, Survey s, long[] counts, String projectName) {
        Actor actor = actor(user, s);
        boolean planner = actor.isReviewer();
        List<SurveyAction> actions = Arrays.stream(SurveyAction.values())
                .filter(a -> SurveyWorkflow.mayPerform(s.getStatus(), a, actor))
                .filter(a -> a != SurveyAction.SUBMIT || counts[0] > 0)
                .toList();
        boolean overdue = s.getDueDate() != null && OPEN.contains(s.getStatus())
                && s.getDueDate().isBefore(LocalDate.now(ZoneOffset.UTC));
        return new SurveyResponse(
                s.getId(), s.getProjectId(), projectName, s.getTitle(), s.getDescription(),
                ref(s.getAssignee()), s.getStatus(), s.getDueDate(), overdue, GeoJson.write(s.getArea()),
                s.getSubmittedAt(), ref(s.getReviewer()), s.getReviewedAt(), s.getReviewComment(),
                counts[0], counts[1], s.getVersion(), s.getCreatedAt(), s.getUpdatedAt(),
                new SurveyResponse.Permissions(planner && s.getStatus() != SurveyStatus.APPROVED, planner,
                        canCapture(user, s), actions));
    }

    private static UserRef ref(User u) {
        return u == null ? null : new UserRef(u.getId(), u.getFullName());
    }

    /** survey id -> [points, photos] */
    private Map<UUID, long[]> counts(Collection<UUID> ids) {
        Map<UUID, long[]> out = new HashMap<>();
        if (ids.isEmpty()) {
            return out;
        }
        jdbc.query("""
                SELECT s.id, count(DISTINCT p.id) AS points, count(ph.id) AS photos
                FROM surveys s
                LEFT JOIN survey_points p ON p.survey_id = s.id
                LEFT JOIN survey_photos ph ON ph.survey_point_id = p.id
                WHERE s.id IN (:ids)
                GROUP BY s.id
                """, Map.of("ids", ids), rs -> {
            out.put(rs.getObject("id", UUID.class), new long[] {rs.getLong("points"), rs.getLong("photos")});
        });
        return out;
    }

    private Map<UUID, String> projectNames(Collection<UUID> ids) {
        return projects.findAllById(Set.copyOf(ids)).stream()
                .collect(Collectors.toMap(Project::getId, Project::getName, (a, b) -> a));
    }

    private static Specification<Survey> inOrganization(UUID orgId) {
        return (root, q, cb) -> {
            Subquery<UUID> sq = q.subquery(UUID.class);
            Root<Project> p = sq.from(Project.class);
            sq.select(p.get("id")).where(cb.equal(p.get("organizationId"), orgId));
            return root.get("projectId").in(sq);
        };
    }

    private static AuditEntry entry(AuditAction action, AuthUser user, Survey s, String summary) {
        return new AuditEntry(action, "SURVEY", s.getId(), user.organizationId(), user.id(), user.email(),
                s.getProjectId(), summary, null);
    }

    static String label(SurveyStatus s) {
        return s.name().replace('_', ' ').toLowerCase();
    }

    private static String verb(SurveyAction a) {
        return a.name().toLowerCase();
    }
}
