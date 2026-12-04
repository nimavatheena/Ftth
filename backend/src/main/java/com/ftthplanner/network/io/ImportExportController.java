package com.ftthplanner.network.io;

import com.ftthplanner.auth.AuthUser;
import com.ftthplanner.common.error.BadRequestException;
import com.ftthplanner.network.io.ImportExportService.ExportFile;
import com.ftthplanner.network.io.ImportExportService.ExportFormat;
import com.ftthplanner.network.io.ImportExportService.ImportOptions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/projects/{projectId}")
@Tag(name = "Import / export", description = "Network data as GeoJSON, KML/KMZ and Shapefile")
public class ImportExportController {

    static final long MAX_IMPORT_BYTES = 25L * 1024 * 1024;

    private final ImportExportService service;

    public ImportExportController(ImportExportService service) {
        this.service = service;
    }

    @GetMapping("/export")
    @Operation(summary = "Download every network feature: format=geojson | kml | shapefile (zip, one set per layer)")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal AuthUser user, @PathVariable UUID projectId,
            @RequestParam(defaultValue = "geojson") String format) {
        ExportFormat f;
        try {
            f = ExportFormat.valueOf(format.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("format must be geojson, kml or shapefile");
        }
        ExportFile file = service.export(user, projectId, f);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.mediaType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .body(file.content());
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN','PLANNER')")
    @Operation(summary = "Import features from .geojson/.json/.kml/.kmz (EPSG:4326). All-or-nothing; "
            + "use dryRun=true to validate first. Features without a 'layer' or type get the defaults.")
    public ImportReport importFile(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable UUID projectId,
            @RequestPart("file") MultipartFile file,
            @RequestParam(defaultValue = "true") boolean dryRun,
            @RequestParam(required = false) String defaultAssetType,
            @RequestParam(defaultValue = "cables") String defaultLineLayer,
            @RequestParam(required = false) String defaultCableType,
            @RequestParam(required = false) String defaultDuctType,
            @RequestParam(required = false) String defaultZoneType) throws IOException {
        if (file.isEmpty()) {
            throw new BadRequestException("No file was uploaded.");
        }
        if (file.getSize() > MAX_IMPORT_BYTES) {
            throw new BadRequestException("The file is larger than 25 MB.");
        }
        return service.importFile(user, projectId, file.getOriginalFilename(), file.getBytes(),
                new ImportOptions(dryRun, defaultAssetType, defaultLineLayer, defaultCableType, defaultDuctType,
                        defaultZoneType));
    }
}
