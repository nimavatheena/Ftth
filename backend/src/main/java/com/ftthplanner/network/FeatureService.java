package com.ftthplanner.network;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ftthplanner.audit.AuditAction;
import com.ftthplanner.audit.AuditEntry;
import com.ftthplanner.audit.AuditService;
import com.ftthplanner.auth.AuthUser;
import com.ftthplanner.common.error.BadRequestException;
import com.ftthplanner.common.error.ConflictException;
import com.ftthplanner.common.error.ForbiddenException;
import com.ftthplanner.common.error.NotFoundException;
import com.ftthplanner.common.geo.BoundingBox;
import com.ftthplanner.common.geo.GeoJson;
import com.ftthplanner.network.domain.NetworkFeature;
import com.ftthplanner.network.dto.FeatureAttributes;
import com.ftthplanner.network.dto.FeatureRequest;
import com.ftthplanner.project.ProjectPermissions;
import com.ftthplanner.project.ProjectRepository;
import jakarta.persistence.EntityManager;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Create / read / update / delete of network features on any layer, exchanged as GeoJSON.
 * Layer differences live in {@link LayerHandler}s; this class only orchestrates.
 */
@Service
public class FeatureService {

    /** Per-layer response cap; the map reloads a smaller area when a response is truncated. */
    static final int MAX_FEATURES = 5000;

    private final Map<Layer, LayerHandler<?, ?>> handlers = new EnumMap<>(Layer.class);
    private final ProjectRepository projects;
    private final AuditService audit;
    private final ObjectMapper json;
    private final Validator validator;
    private final JdbcTemplate jdbc;
    private final NetworkMaintenance maintenance;
    private final EntityManager entityManager;

    public FeatureService(List<LayerHandler<?, ?>> handlers, ProjectRepository projects, AuditService audit,
            ObjectMapper json, Validator validator, JdbcTemplate jdbc, NetworkMaintenance maintenance,
            EntityManager entityManager) {
        handlers.forEach(h -> this.handlers.put(h.layer(), h));
        this.projects = projects;
        this.audit = audit;
        this.json = json;
        this.validator = validator;
        this.jdbc = jdbc;
        this.maintenance = maintenance;
        this.entityManager = entityManager;
    }

    // ------------------------------------------------------------------ public API

    @Transactional(readOnly = true)
    public ObjectNode list(AuthUser user, UUID projectId, Layer layer, BoundingBox bbox) {
        requireProject(user, projectId);
        return list(handler(layer), projectId, bbox);
    }

    @Transactional(readOnly = true)
    public ObjectNode get(AuthUser user, UUID projectId, Layer layer, UUID id) {
        requireProject(user, projectId);
        return get(handler(layer), projectId, id);
    }

    @Transactional
    public ObjectNode create(AuthUser user, UUID projectId, Layer layer, FeatureRequest req) {
        requireEditable(user, projectId);
        return create(handler(layer), user, projectId, req);
    }

    @Transactional
    public ObjectNode update(AuthUser user, UUID projectId, Layer layer, UUID id, FeatureRequest req) {
        requireEditable(user, projectId);
        return update(handler(layer), user, projectId, id, req);
    }

    @Transactional
    public void delete(AuthUser user, UUID projectId, Layer layer, UUID id) {
        requireEditable(user, projectId);
        delete(handler(layer), user, projectId, id);
    }

    /** Every feature of every layer (for export). */
    @Transactional(readOnly = true)
    public List<ObjectNode> allFeatures(AuthUser user, UUID projectId) {
        requireProject(user, projectId);
        List<ObjectNode> out = new java.util.ArrayList<>();
        for (Layer layer : Layer.values()) {
            collectAll(handler(layer), projectId, out);
        }
        return out;
    }

    private <E extends NetworkFeature, A extends FeatureAttributes> void collectAll(
            LayerHandler<E, A> h, UUID projectId, List<ObjectNode> out) {
        h.repository().findAllInProject(projectId, Integer.MAX_VALUE).forEach(e -> out.add(toFeature(h, e)));
    }

    /** One feature to import, already assigned to a layer. */
    public record ImportItem(int index, String name, Layer layer, JsonNode geometry, JsonNode properties) {}

    /**
     * Validates every item exactly as a single create would; persists all of them only if none
     * failed and this isn't a dry run. Derived data and the audit entry are written once.
     */
    @Transactional
    public com.ftthplanner.network.io.ImportReport importFeatures(AuthUser user, UUID projectId, String format,
            int featuresRead, List<ImportItem> items, List<com.ftthplanner.network.io.ImportReport.ImportError> readErrors,
            boolean dryRun) {
        requireEditable(user, projectId);
        var errors = new java.util.ArrayList<>(readErrors);
        Map<Layer, List<NetworkFeature>> pending = new EnumMap<>(Layer.class);
        for (ImportItem item : items) {
            try {
                pending.computeIfAbsent(item.layer(), k -> new java.util.ArrayList<>())
                        .add(build(handler(item.layer()), projectId, item));
            } catch (BadRequestException e) {
                errors.add(new com.ftthplanner.network.io.ImportReport.ImportError(item.index(), item.name(), e.getMessage()));
            } catch (ConstraintViolationException e) {
                String msg = e.getConstraintViolations().stream()
                        .map(v -> v.getPropertyPath() + " " + v.getMessage())
                        .sorted()
                        .collect(java.util.stream.Collectors.joining("; "));
                errors.add(new com.ftthplanner.network.io.ImportReport.ImportError(item.index(), item.name(), msg));
            }
        }
        Map<String, Integer> byLayer = new java.util.LinkedHashMap<>();
        for (Layer l : Layer.values()) {
            byLayer.put(l.path(), pending.getOrDefault(l, List.of()).size());
        }
        boolean ok = errors.isEmpty() && !items.isEmpty();
        if (ok && !dryRun) {
            pending.forEach((layer, entities) -> saveAll(handler(layer), entities));
            entityManager.flush();
            afterWrite(projectId, null);
            audit.record(new AuditEntry(AuditAction.IMPORT, "PROJECT", projectId, user.organizationId(), user.id(),
                    user.email(), projectId, "Imported " + items.size() + " features from " + format, null));
        }
        errors.sort(java.util.Comparator.comparingInt(com.ftthplanner.network.io.ImportReport.ImportError::index));
        return new com.ftthplanner.network.io.ImportReport(format, featuresRead, byLayer,
                errors.stream().limit(com.ftthplanner.network.io.ImportReport.MAX_ERRORS).toList(), errors.size(),
                dryRun, ok && !dryRun);
    }

    private <E extends NetworkFeature, A extends FeatureAttributes> E build(
            LayerHandler<E, A> h, UUID projectId, ImportItem item) {
        A attrs = parseAttributes(item.properties(), h.attributesType());
        E e = h.newEntity(projectId);
        applyCommon(e, attrs);
        h.apply(e, attrs);
        e.setGeom(GeoJson.read(item.geometry(), h.geometryType(), "geometry"));
        return e;
    }

    @SuppressWarnings("unchecked")
    private <E extends NetworkFeature, A extends FeatureAttributes> void saveAll(
            LayerHandler<E, A> h, List<NetworkFeature> entities) {
        h.repository().saveAll((List<E>) (List<?>) entities);
    }

    // ------------------------------------------------------------------ generic implementations

    private <E extends NetworkFeature, A extends FeatureAttributes> ObjectNode list(
            LayerHandler<E, A> h, UUID projectId, BoundingBox bbox) {
        List<E> rows = bbox == null
                ? h.repository().findAllInProject(projectId, MAX_FEATURES + 1)
                : h.repository().findInBbox(projectId, bbox.minX(), bbox.minY(), bbox.maxX(), bbox.maxY(),
                        MAX_FEATURES + 1);
        ObjectNode fc = json.createObjectNode();
        fc.put("type", "FeatureCollection");
        ArrayNode features = fc.putArray("features");
        rows.stream().limit(MAX_FEATURES).forEach(e -> features.add(toFeature(h, e)));
        fc.put("truncated", rows.size() > MAX_FEATURES);
        return fc;
    }

    private <E extends NetworkFeature, A extends FeatureAttributes> ObjectNode get(
            LayerHandler<E, A> h, UUID projectId, UUID id) {
        return toFeature(h, load(h, projectId, id));
    }

    private <E extends NetworkFeature, A extends FeatureAttributes> ObjectNode create(
            LayerHandler<E, A> h, AuthUser user, UUID projectId, FeatureRequest req) {
        A attrs = parseAttributes(req.properties(), h.attributesType());
        E e = h.newEntity(projectId);
        applyCommon(e, attrs);
        h.apply(e, attrs);
        e.setGeom(GeoJson.read(req.geometry(), h.geometryType(), "geometry"));
        h.repository().saveAndFlush(e); // flush: re-reads trigger-computed length/area
        afterWrite(projectId, e);
        audit.record(entry(AuditAction.CREATE, user, h, e, "Added "));
        return toFeature(h, e);
    }

    private <E extends NetworkFeature, A extends FeatureAttributes> ObjectNode update(
            LayerHandler<E, A> h, AuthUser user, UUID projectId, UUID id, FeatureRequest req) {
        JsonNode version = req.properties().get("version");
        if (version == null || !version.canConvertToLong()) {
            throw new BadRequestException("properties.version is required when updating a feature");
        }
        E e = load(h, projectId, id);
        if (e.getVersion() != version.asLong()) {
            throw new ConflictException("This feature was changed by someone else. Reload and try again.");
        }
        A attrs = parseAttributes(req.properties(), h.attributesType());
        applyCommon(e, attrs);
        h.apply(e, attrs);
        e.setGeom(GeoJson.read(req.geometry(), h.geometryType(), "geometry"));
        h.repository().saveAndFlush(e);
        afterWrite(projectId, e);
        audit.record(entry(AuditAction.UPDATE, user, h, e, "Updated "));
        return toFeature(h, e);
    }

    private <E extends NetworkFeature, A extends FeatureAttributes> void delete(
            LayerHandler<E, A> h, AuthUser user, UUID projectId, UUID id) {
        E e = load(h, projectId, id);
        audit.record(entry(AuditAction.DELETE, user, h, e, "Deleted "));
        h.repository().delete(e);
        entityManager.flush();
        afterWrite(projectId, null);
    }

    // ------------------------------------------------------------------ helpers

    private <E extends NetworkFeature, A extends FeatureAttributes> E load(
            LayerHandler<E, A> h, UUID projectId, UUID id) {
        return h.repository().findByIdAndProjectId(id, projectId)
                .orElseThrow(() -> new NotFoundException("Feature", id));
    }

    private <E extends NetworkFeature, A extends FeatureAttributes> ObjectNode toFeature(LayerHandler<E, A> h, E e) {
        ObjectNode f = json.createObjectNode();
        f.put("type", "Feature");
        f.put("id", e.getId().toString());
        f.set("geometry", GeoJson.write(e.getGeom()));
        ObjectNode p = f.putObject("properties");
        p.put("layer", h.layer().path());
        p.put("code", e.getCode());
        p.put("name", e.getName());
        p.put("status", e.getStatus().name());
        p.put("notes", e.getNotes());
        h.writeProperties(e, p);
        p.put("version", e.getVersion());
        p.put("updatedAt", e.getUpdatedAt() == null ? null : e.getUpdatedAt().toString());
        return f;
    }

    private <A> A parseAttributes(JsonNode properties, Class<A> type) {
        if (properties == null || !properties.isObject()) {
            throw new BadRequestException("properties must be an object");
        }
        A attrs;
        try {
            attrs = json.treeToValue(properties, type);
        } catch (JsonMappingException e) {
            String field = e.getPath().isEmpty() ? "properties" : e.getPath().getLast().getFieldName();
            throw new BadRequestException("Invalid value for '" + field + "'");
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new BadRequestException("properties could not be read");
        }
        Set<ConstraintViolation<A>> violations = validator.validate(attrs);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }
        return attrs;
    }

    private static void applyCommon(NetworkFeature e, FeatureAttributes a) {
        e.setCode(Strings.blankToNull(a.code()));
        e.setName(Strings.blankToNull(a.name()));
        if (a.status() != null) {
            e.setStatus(a.status());
        }
        e.setNotes(Strings.blankToNull(a.notes()));
    }

    private void requireProject(AuthUser user, UUID projectId) {
        if (!projects.existsByIdAndOrganizationId(projectId, user.organizationId())) {
            throw new NotFoundException("Project", projectId);
        }
    }

    private void requireEditable(AuthUser user, UUID projectId) {
        requireProject(user, projectId);
        if (!ProjectPermissions.canEdit(user)) {
            throw new ForbiddenException("Only administrators and planners can edit the network.");
        }
    }

    /**
     * Recomputes derived network data (connections, containers, homes passed) and re-reads the
     * written entity so the response carries them. Also bumps the project's updated_at (not its version).
     */
    void afterWrite(UUID projectId, NetworkFeature written) {
        maintenance.refresh(projectId);
        jdbc.update("UPDATE projects SET updated_at = now() WHERE id = ?", projectId);
        if (written != null) {
            entityManager.refresh(written);
        }
    }

    private LayerHandler<?, ?> handler(Layer layer) {
        return handlers.get(layer);
    }

    private <E extends NetworkFeature, A extends FeatureAttributes> AuditEntry entry(
            AuditAction action, AuthUser user, LayerHandler<E, A> h, E e, String verb) {
        String label = e.getName() != null ? e.getName() : e.getCode();
        String summary = verb + h.describe(e) + (label == null ? "" : " " + label);
        return new AuditEntry(action, h.layer().auditType(), e.getId(), user.organizationId(), user.id(),
                user.email(), e.getProjectId(), summary, null);
    }
}
