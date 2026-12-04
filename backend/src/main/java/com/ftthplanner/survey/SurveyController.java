package com.ftthplanner.survey;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ftthplanner.auth.AuthUser;
import com.ftthplanner.common.geo.BoundingBox;
import com.ftthplanner.common.web.PageResponse;
import com.ftthplanner.common.web.SortGuard;
import java.util.Set;
import com.ftthplanner.network.dto.FeatureRequest;
import com.ftthplanner.project.dto.UserRef;
import com.ftthplanner.survey.SurveyPointService.PhotoContent;
import com.ftthplanner.survey.domain.SurveyStatus;
import com.ftthplanner.survey.dto.PhotoResponse;
import com.ftthplanner.survey.dto.SurveyRequest;
import com.ftthplanner.survey.dto.SurveyResponse;
import com.ftthplanner.survey.dto.TransitionRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.InputStreamResource;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Surveys", description = "Field survey tasks, captured points and photos")
public class SurveyController {

    private final SurveyService surveys;
    private final SurveyPointService points;

    public SurveyController(SurveyService surveys, SurveyPointService points) {
        this.surveys = surveys;
        this.points = points;
    }

    // ------------------------------------------------------------------ tasks

    @GetMapping("/surveys")
    @Operation(summary = "List surveys; mine=true limits to surveys assigned to me")
    public PageResponse<SurveyResponse> list(
            @AuthenticationPrincipal AuthUser user,
            @RequestParam(required = false) UUID projectId,
            @RequestParam(required = false) SurveyStatus status,
            @RequestParam(defaultValue = "false") boolean mine,
            @PageableDefault(size = 20, sort = "updatedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return surveys.list(user, projectId, status, mine, SortGuard.allow(pageable, Set.of("title", "status", "dueDate", "createdAt", "updatedAt")));
    }

    @GetMapping("/surveys/assignee-candidates")
    @PreAuthorize("hasAnyRole('ADMIN','PLANNER')")
    public List<UserRef> assigneeCandidates(@AuthenticationPrincipal AuthUser user) {
        return surveys.assigneeCandidates(user);
    }

    @PostMapping("/projects/{projectId}/surveys")
    @PreAuthorize("hasAnyRole('ADMIN','PLANNER')")
    @Operation(summary = "Create a survey task in a project (ADMIN, PLANNER)")
    public ResponseEntity<SurveyResponse> create(@AuthenticationPrincipal AuthUser user,
            @PathVariable UUID projectId, @Valid @RequestBody SurveyRequest req) {
        SurveyResponse created = surveys.create(user, projectId, req);
        return ResponseEntity.created(URI.create("/api/v1/surveys/" + created.id())).body(created);
    }

    @GetMapping("/surveys/{id}")
    public SurveyResponse get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return surveys.get(user, id);
    }

    @PutMapping("/surveys/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','PLANNER')")
    public SurveyResponse update(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @Valid @RequestBody SurveyRequest req) {
        return surveys.update(user, id, req);
    }

    @DeleteMapping("/surveys/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','PLANNER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        surveys.delete(user, id);
    }

    @PostMapping("/surveys/{id}/transitions")
    @Operation(summary = "Workflow: START, SUBMIT (assignee), APPROVE, REJECT (reviewer; comment required), REOPEN")
    public SurveyResponse transition(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @Valid @RequestBody TransitionRequest req) {
        return surveys.transition(user, id, req);
    }

    // ------------------------------------------------------------------ points

    @GetMapping("/surveys/{id}/points")
    @Operation(summary = "Captured points as a GeoJSON FeatureCollection (with photo metadata)")
    public ObjectNode points(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return points.list(user, id);
    }

    @PutMapping("/surveys/{id}/points/{pointId}")
    @Operation(summary = "Create or replace a point. pointId is generated on the device, so retries are idempotent")
    public ObjectNode upsertPoint(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @PathVariable UUID pointId, @Valid @RequestBody FeatureRequest req) {
        return points.upsert(user, id, pointId, req);
    }

    @DeleteMapping("/surveys/{id}/points/{pointId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePoint(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @PathVariable UUID pointId) {
        points.delete(user, id, pointId);
    }

    // ------------------------------------------------------------------ photos

    @PostMapping(value = "/surveys/{id}/points/{pointId}/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Upload a photo (JPEG, PNG, WebP, HEIC; max 15 MB, 10 per point)")
    public PhotoResponse uploadPhoto(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @PathVariable UUID pointId, @RequestPart("file") MultipartFile file,
            @RequestParam(required = false) String caption) {
        return points.addPhoto(user, id, pointId, file, caption);
    }

    @GetMapping("/surveys/{id}/photos/{photoId}")
    @Operation(summary = "Photo bytes (requires the bearer token; the UI loads it as a blob)")
    public ResponseEntity<InputStreamResource> photo(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @PathVariable UUID photoId) {
        PhotoContent c = points.openPhoto(user, id, photoId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(c.contentType()))
                .contentLength(c.size())
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(c.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(new InputStreamResource(c.stream()));
    }

    @DeleteMapping("/surveys/{id}/photos/{photoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePhoto(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @PathVariable UUID photoId) {
        points.deletePhoto(user, id, photoId);
    }

    // ------------------------------------------------------------------ map overlay

    @GetMapping("/projects/{projectId}/survey-points")
    @Operation(summary = "All survey points of a project with their survey's status (network map overlay)")
    public ObjectNode projectPoints(@AuthenticationPrincipal AuthUser user, @PathVariable UUID projectId,
            @RequestParam(required = false) BoundingBox bbox) {
        return points.projectPoints(user, projectId, bbox);
    }
}
