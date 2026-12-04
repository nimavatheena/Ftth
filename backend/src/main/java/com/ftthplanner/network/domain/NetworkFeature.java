package com.ftthplanner.network.domain;

import com.ftthplanner.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;
import java.util.UUID;
import org.locationtech.jts.geom.Geometry;

/**
 * Columns shared by network_assets, cables, ducts and zones. Each subclass maps its own
 * {@code geom} column with the concrete JTS type (Point / LineString / Polygon).
 */
@MappedSuperclass
public abstract class NetworkFeature extends AuditableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    @Column(length = 50)
    private String code;

    @Column(length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FeatureStatus status = FeatureStatus.PLANNED;

    @Column(columnDefinition = "text")
    private String notes;

    @Version
    @Column(nullable = false)
    private long version;

    protected NetworkFeature() {}

    protected NetworkFeature(UUID projectId) {
        this.projectId = projectId;
    }

    public abstract Geometry getGeom();

    /** @throws ClassCastException if the geometry type doesn't match the table; callers validate first. */
    public abstract void setGeom(Geometry geom);

    public UUID getId() {
        return id;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public FeatureStatus getStatus() {
        return status;
    }

    public void setStatus(FeatureStatus status) {
        this.status = status;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public long getVersion() {
        return version;
    }
}
