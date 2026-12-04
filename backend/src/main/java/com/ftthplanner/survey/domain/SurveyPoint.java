package com.ftthplanner.survey.domain;

import com.ftthplanner.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.locationtech.jts.geom.Point;

/**
 * One captured location. The id is generated on the device, so a capture sent twice
 * (offline retry) updates the same row instead of creating a duplicate.
 */
@Entity
@Table(name = "survey_points")
public class SurveyPoint extends AuditableEntity {

    @Id
    private UUID id;

    @Column(name = "survey_id", nullable = false, updatable = false)
    private UUID surveyId;

    @Column(columnDefinition = "geometry(Point,4326)", nullable = false)
    private Point geom;

    @Column(name = "gps_accuracy_m", precision = 8, scale = 2)
    private BigDecimal gpsAccuracyM;

    @Column(name = "captured_at", nullable = false)
    private Instant capturedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "pole_condition", length = 20)
    private PoleCondition poleCondition;

    @Enumerated(EnumType.STRING)
    @Column(name = "duct_availability", length = 20)
    private DuctAvailability ductAvailability;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Obstruction obstruction;

    @Enumerated(EnumType.STRING)
    @Column(name = "building_type", length = 20)
    private BuildingType buildingType;

    @Column(name = "homes_count")
    private Integer homesCount;

    @Column(columnDefinition = "text")
    private String remarks;

    /** Wrapper type: null marks a new row for Spring Data even though the id is preset. */
    @Version
    @Column(nullable = false)
    private Long version;

    protected SurveyPoint() {}

    public SurveyPoint(UUID id, UUID surveyId) {
        this.id = id;
        this.surveyId = surveyId;
    }

    public UUID getId() {
        return id;
    }

    public UUID getSurveyId() {
        return surveyId;
    }

    public Point getGeom() {
        return geom;
    }

    public void setGeom(Point geom) {
        this.geom = geom;
    }

    public BigDecimal getGpsAccuracyM() {
        return gpsAccuracyM;
    }

    public void setGpsAccuracyM(BigDecimal gpsAccuracyM) {
        this.gpsAccuracyM = gpsAccuracyM;
    }

    public Instant getCapturedAt() {
        return capturedAt;
    }

    public void setCapturedAt(Instant capturedAt) {
        this.capturedAt = capturedAt;
    }

    public PoleCondition getPoleCondition() {
        return poleCondition;
    }

    public void setPoleCondition(PoleCondition poleCondition) {
        this.poleCondition = poleCondition;
    }

    public DuctAvailability getDuctAvailability() {
        return ductAvailability;
    }

    public void setDuctAvailability(DuctAvailability ductAvailability) {
        this.ductAvailability = ductAvailability;
    }

    public Obstruction getObstruction() {
        return obstruction;
    }

    public void setObstruction(Obstruction obstruction) {
        this.obstruction = obstruction;
    }

    public BuildingType getBuildingType() {
        return buildingType;
    }

    public void setBuildingType(BuildingType buildingType) {
        this.buildingType = buildingType;
    }

    public Integer getHomesCount() {
        return homesCount;
    }

    public void setHomesCount(Integer homesCount) {
        this.homesCount = homesCount;
    }

    public String getRemarks() {
        return remarks;
    }

    public void setRemarks(String remarks) {
        this.remarks = remarks;
    }

    public Long getVersion() {
        return version;
    }
}
