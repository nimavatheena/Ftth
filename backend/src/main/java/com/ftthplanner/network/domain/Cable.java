package com.ftthplanner.network.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.LineString;

@Entity
@Table(name = "cables")
public class Cable extends NetworkFeature {

    @Enumerated(EnumType.STRING)
    @Column(name = "cable_type", nullable = false, length = 20)
    private CableType cableType;

    @Column(name = "core_count")
    private Integer coreCount;

    @Column(name = "fiber_type", nullable = false, length = 20)
    private String fiberType = "G.652D";

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private CableInstallation installation;

    @Column(name = "slack_m", nullable = false, precision = 10, scale = 2)
    private BigDecimal slackM = BigDecimal.ZERO;

    /** Geodesic length, maintained by the trg_cables_length trigger and re-read after every write. */
    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "length_m", insertable = false, updatable = false, precision = 12, scale = 2)
    private BigDecimal lengthM;

    /** Asset at the first vertex, maintained by NetworkMaintenance; read-only here. */
    @Column(name = "from_asset_id", insertable = false, updatable = false)
    private UUID fromAssetId;

    /** Asset at the last vertex, maintained by NetworkMaintenance; read-only here. */
    @Column(name = "to_asset_id", insertable = false, updatable = false)
    private UUID toAssetId;

    @Column(columnDefinition = "geometry(LineString,4326)", nullable = false)
    private LineString geom;

    protected Cable() {}

    public Cable(UUID projectId) {
        super(projectId);
    }

    @Override
    public LineString getGeom() {
        return geom;
    }

    @Override
    public void setGeom(Geometry geom) {
        this.geom = (LineString) geom;
    }

    public CableType getCableType() {
        return cableType;
    }

    public void setCableType(CableType cableType) {
        this.cableType = cableType;
    }

    public Integer getCoreCount() {
        return coreCount;
    }

    public void setCoreCount(Integer coreCount) {
        this.coreCount = coreCount;
    }

    public String getFiberType() {
        return fiberType;
    }

    public void setFiberType(String fiberType) {
        this.fiberType = fiberType;
    }

    public CableInstallation getInstallation() {
        return installation;
    }

    public void setInstallation(CableInstallation installation) {
        this.installation = installation;
    }

    public BigDecimal getSlackM() {
        return slackM;
    }

    public void setSlackM(BigDecimal slackM) {
        this.slackM = slackM;
    }

    public BigDecimal getLengthM() {
        return lengthM;
    }

    public UUID getFromAssetId() {
        return fromAssetId;
    }

    public UUID getToAssetId() {
        return toAssetId;
    }
}
