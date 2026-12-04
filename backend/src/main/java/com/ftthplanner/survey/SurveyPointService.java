package com.ftthplanner.survey;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ftthplanner.auth.AuthUser;
import com.ftthplanner.common.error.BadRequestException;
import com.ftthplanner.common.error.ConflictException;
import com.ftthplanner.common.error.ForbiddenException;
import com.ftthplanner.common.error.NotFoundException;
import com.ftthplanner.common.geo.BoundingBox;
import com.ftthplanner.common.geo.GeoJson;
import com.ftthplanner.network.dto.FeatureRequest;
import com.ftthplanner.project.ProjectRepository;
import com.ftthplanner.survey.domain.Survey;
import com.ftthplanner.survey.domain.SurveyPhoto;
import com.ftthplanner.survey.domain.SurveyPoint;
import com.ftthplanner.survey.dto.PhotoResponse;
import com.ftthplanner.survey.dto.SurveyPointAttributes;
import com.ftthplanner.survey.storage.ImageType;
import com.ftthplanner.survey.storage.PhotoStorage;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.locationtech.jts.geom.Point;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** Survey points and their photos. */
@Service
public class SurveyPointService {

    static final int MAX_PHOTOS_PER_POINT = 10;
    /** The multipart limit is higher (imports); photos have their own. */
    static final long MAX_PHOTO_BYTES = 15L * 1024 * 1024;
    private static final int MAX_MAP_POINTS = 5000;

    private final SurveyService surveys;
    private final SurveyPointRepository points;
    private final SurveyPhotoRepository photos;
    private final PhotoStorage storage;
    private final SurveyFiles files;
    private final ProjectRepository projects;
    private final ObjectMapper json;
    private final Validator validator;
    private final JdbcTemplate jdbc;

    public SurveyPointService(SurveyService surveys, SurveyPointRepository points, SurveyPhotoRepository photos,
            PhotoStorage storage, SurveyFiles files, ProjectRepository projects, ObjectMapper json,
            Validator validator, JdbcTemplate jdbc) {
        this.surveys = surveys;
        this.points = points;
        this.photos = photos;
        this.storage = storage;
        this.files = files;
        this.projects = projects;
        this.json = json;
        this.validator = validator;
        this.jdbc = jdbc;
    }

    /** A photo's bytes for streaming to the client. */
    public record PhotoContent(String contentType, String fileName, long size, InputStream stream) {}

    // ------------------------------------------------------------------ points

    @Transactional(readOnly = true)
    public ObjectNode list(AuthUser user, UUID surveyId) {
        surveys.load(user, surveyId);
        List<SurveyPoint> rows = points.findBySurveyIdOrderByCapturedAtAsc(surveyId);
        Map<UUID, List<SurveyPhoto>> byPoint = rows.isEmpty() ? Map.of()
                : photos.findBySurveyPointIdInOrderByCreatedAtAsc(rows.stream().map(SurveyPoint::getId).toList())
                        .stream().collect(Collectors.groupingBy(SurveyPhoto::getSurveyPointId));
        ObjectNode fc = json.createObjectNode();
        fc.put("type", "FeatureCollection");
        ArrayNode features = fc.putArray("features");
        rows.forEach(p -> features.add(toFeature(p, byPoint.getOrDefault(p.getId(), List.of()))));
        return fc;
    }

    /**
     * Creates or replaces a point with a client-generated id. Sending the same request twice
     * (e.g. an offline retry) is harmless.
     */
    @Transactional
    public ObjectNode upsert(AuthUser user, UUID surveyId, UUID pointId, FeatureRequest req) {
        Survey survey = requireCapture(user, surveyId);
        SurveyPointAttributes a = parse(req.properties());
        Point geom = GeoJson.read(req.geometry(), Point.class, "geometry");

        SurveyPoint p = points.findById(pointId).orElse(null);
        if (p != null && !p.getSurveyId().equals(surveyId)) {
            throw new ConflictException("This point id belongs to another survey.");
        }
        if (p == null) {
            p = new SurveyPoint(pointId, surveyId);
        }
        p.setGeom(geom);
        p.setGpsAccuracyM(a.gpsAccuracyM());
        p.setCapturedAt(a.capturedAt() != null ? a.capturedAt() : p.getCapturedAt() != null ? p.getCapturedAt() : Instant.now());
        p.setPoleCondition(a.poleCondition());
        p.setDuctAvailability(a.ductAvailability());
        p.setObstruction(a.obstruction());
        p.setBuildingType(a.buildingType());
        p.setHomesCount(a.homesCount());
        p.setRemarks(a.remarks() == null || a.remarks().isBlank() ? null : a.remarks().trim());
        points.saveAndFlush(p);
        surveys.markInProgress(user, survey);
        return toFeature(p, photos.findBySurveyPointId(p.getId()));
    }

    @Transactional
    public void delete(AuthUser user, UUID surveyId, UUID pointId) {
        requireCapture(user, surveyId);
        SurveyPoint p = loadPoint(surveyId, pointId);
        points.delete(p); // photo rows cascade
        files.deletePointAfterCommit(surveyId, pointId);
    }

    // ------------------------------------------------------------------ photos

    @Transactional
    public PhotoResponse addPhoto(AuthUser user, UUID surveyId, UUID pointId, MultipartFile file, String caption) {
        requireCapture(user, surveyId);
        loadPoint(surveyId, pointId);
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("No photo was uploaded.");
        }
        if (file.getSize() > MAX_PHOTO_BYTES) {
            throw new BadRequestException("Photos can be at most 15 MB.");
        }
        if (photos.countBySurveyPointId(pointId) >= MAX_PHOTOS_PER_POINT) {
            throw new BadRequestException("A point can have at most " + MAX_PHOTOS_PER_POINT + " photos.");
        }
        byte[] data;
        try {
            data = file.getBytes();
        } catch (IOException e) {
            throw new BadRequestException("The upload could not be read.");
        }
        ImageType type = ImageType.detect(data)
                .orElseThrow(() -> new BadRequestException("Only JPEG, PNG, WebP or HEIC photos are accepted."));

        UUID photoId = UUID.randomUUID();
        String key = SurveyFiles.photoKey(surveyId, pointId, photoId, type.extension());
        try {
            storage.save(key, data);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not store photo", e);
        }
        // If the DB insert fails, don't leave an orphaned file behind.
        try {
            SurveyPhoto photo = photos.saveAndFlush(new SurveyPhoto(pointId, key, safeFileName(file, type),
                    type.mediaType(), data.length, caption == null || caption.isBlank() ? null : caption.trim()));
            return toResponse(photo);
        } catch (RuntimeException e) {
            try {
                storage.delete(key);
            } catch (IOException ignored) {
                // best effort
            }
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public PhotoContent openPhoto(AuthUser user, UUID surveyId, UUID photoId) {
        surveys.load(user, surveyId);
        SurveyPhoto photo = loadPhoto(surveyId, photoId);
        try {
            return new PhotoContent(photo.getContentType(), photo.getFileName(), photo.getSizeBytes(),
                    storage.open(photo.getStorageKey()));
        } catch (IOException e) {
            throw new NotFoundException("Photo file", photoId);
        }
    }

    @Transactional
    public void deletePhoto(AuthUser user, UUID surveyId, UUID photoId) {
        requireCapture(user, surveyId);
        SurveyPhoto photo = loadPhoto(surveyId, photoId);
        photos.delete(photo);
        files.deleteFileAfterCommit(photo.getStorageKey());
    }

    // ------------------------------------------------------------------ project map overlay

    /** All survey points of a project (optionally within a bbox), with their survey's status, for the network map. */
    @Transactional(readOnly = true)
    public ObjectNode projectPoints(AuthUser user, UUID projectId, BoundingBox bbox) {
        if (!projects.existsByIdAndOrganizationId(projectId, user.organizationId())) {
            throw new NotFoundException("Project", projectId);
        }
        String sql = """
                SELECT sp.id, ST_X(sp.geom) AS lon, ST_Y(sp.geom) AS lat, sp.captured_at, sp.building_type,
                       sp.homes_count, sp.pole_condition, s.id AS survey_id, s.title, s.status,
                       (SELECT count(*) FROM survey_photos ph WHERE ph.survey_point_id = sp.id) AS photo_count
                FROM survey_points sp JOIN surveys s ON s.id = sp.survey_id
                WHERE s.project_id = ?
                """ + (bbox == null ? "" : " AND sp.geom && ST_MakeEnvelope(?, ?, ?, ?, 4326)") + " LIMIT " + (MAX_MAP_POINTS + 1);
        Object[] args = bbox == null ? new Object[] {projectId}
                : new Object[] {projectId, bbox.minX(), bbox.minY(), bbox.maxX(), bbox.maxY()};

        ObjectNode fc = json.createObjectNode();
        fc.put("type", "FeatureCollection");
        ArrayNode features = fc.putArray("features");
        int[] n = {0};
        jdbc.query(sql, rs -> {
            if (++n[0] > MAX_MAP_POINTS) {
                return;
            }
            ObjectNode f = features.addObject();
            f.put("type", "Feature");
            f.put("id", rs.getString("id"));
            ObjectNode g = f.putObject("geometry");
            g.put("type", "Point");
            g.putArray("coordinates").add(rs.getDouble("lon")).add(rs.getDouble("lat"));
            ObjectNode p = f.putObject("properties");
            p.put("layer", "surveyPoints");
            p.put("surveyId", rs.getString("survey_id"));
            p.put("surveyTitle", rs.getString("title"));
            p.put("surveyStatus", rs.getString("status"));
            p.put("capturedAt", rs.getTimestamp("captured_at").toInstant().toString());
            p.put("buildingType", rs.getString("building_type"));
            p.put("homesCount", (Integer) rs.getObject("homes_count"));
            p.put("poleCondition", rs.getString("pole_condition"));
            p.put("photoCount", rs.getLong("photo_count"));
        }, args);
        fc.put("truncated", n[0] > MAX_MAP_POINTS);
        return fc;
    }

    // ------------------------------------------------------------------ helpers

    private Survey requireCapture(AuthUser user, UUID surveyId) {
        Survey s = surveys.load(user, surveyId);
        if (!SurveyService.canCapture(user, s)) {
            throw SurveyWorkflow.isCapturable(s.getStatus())
                    ? new ForbiddenException("Only the assigned surveyor can capture points for this survey.")
                    : new ConflictException("This survey is " + SurveyService.label(s.getStatus())
                            + " and can't be changed. It must be reopened first.");
        }
        return s;
    }

    private SurveyPoint loadPoint(UUID surveyId, UUID pointId) {
        return points.findById(pointId)
                .filter(p -> p.getSurveyId().equals(surveyId))
                .orElseThrow(() -> new NotFoundException("Survey point", pointId));
    }

    private SurveyPhoto loadPhoto(UUID surveyId, UUID photoId) {
        SurveyPhoto photo = photos.findById(photoId).orElseThrow(() -> new NotFoundException("Photo", photoId));
        loadPoint(surveyId, photo.getSurveyPointId()); // photo must belong to this survey
        return photo;
    }

    private SurveyPointAttributes parse(JsonNode properties) {
        if (properties == null || !properties.isObject()) {
            throw new BadRequestException("properties must be an object");
        }
        SurveyPointAttributes a;
        try {
            a = json.treeToValue(properties, SurveyPointAttributes.class);
        } catch (JsonMappingException e) {
            String field = e.getPath().isEmpty() ? "properties" : e.getPath().getLast().getFieldName();
            throw new BadRequestException("Invalid value for '" + field + "'");
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new BadRequestException("properties could not be read");
        }
        Set<ConstraintViolation<SurveyPointAttributes>> v = validator.validate(a);
        if (!v.isEmpty()) {
            throw new ConstraintViolationException(v);
        }
        return a;
    }

    private ObjectNode toFeature(SurveyPoint p, List<SurveyPhoto> pointPhotos) {
        ObjectNode f = json.createObjectNode();
        f.put("type", "Feature");
        f.put("id", p.getId().toString());
        f.set("geometry", GeoJson.write(p.getGeom()));
        ObjectNode props = f.putObject("properties");
        props.put("surveyId", p.getSurveyId().toString());
        props.put("gpsAccuracyM", p.getGpsAccuracyM());
        props.put("capturedAt", p.getCapturedAt().toString());
        props.put("poleCondition", p.getPoleCondition() == null ? null : p.getPoleCondition().name());
        props.put("ductAvailability", p.getDuctAvailability() == null ? null : p.getDuctAvailability().name());
        props.put("obstruction", p.getObstruction() == null ? null : p.getObstruction().name());
        props.put("buildingType", p.getBuildingType() == null ? null : p.getBuildingType().name());
        props.put("homesCount", p.getHomesCount());
        props.put("remarks", p.getRemarks());
        props.put("version", p.getVersion());
        props.set("photos", json.valueToTree(pointPhotos.stream().map(SurveyPointService::toResponse).toList()));
        return f;
    }

    private static PhotoResponse toResponse(SurveyPhoto ph) {
        return new PhotoResponse(ph.getId(), ph.getSurveyPointId(), ph.getCaption(), ph.getContentType(),
                ph.getSizeBytes(), ph.getCreatedAt());
    }

    /** Keeps only a harmless base name; the extension always matches the detected type. */
    private static String safeFileName(MultipartFile file, ImageType type) {
        String original = file.getOriginalFilename() == null ? "photo" : file.getOriginalFilename();
        String base = original.replaceAll(".*[/\\\\]", "").replaceAll("\\.[^.]*$", "")
                .replaceAll("[^A-Za-z0-9._ -]", "_");
        if (base.isBlank()) {
            base = "photo";
        }
        return (base.length() > 100 ? base.substring(0, 100) : base) + "." + type.extension();
    }
}
