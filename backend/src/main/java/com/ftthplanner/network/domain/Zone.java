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
import org.locationtech.jts.geom.Polygon;

@Entity
@Table(name = "zones")
public class Zone extends NetworkFeature {

    @Enumerated(EnumType.STRING)
    @Column(name = "zone_type", nullable = false, length = 20)
    private ZoneType zoneType;

    /** Cached count, computed by network logic in phase 6; read-only here. */
    @Column(name = "homes_passed", insertable = false, updatable = false)
    private Integer homesPassed;

    /** Geodesic area, maintained by the trg_zones_area trigger. */
    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "area_m2", insertable = false, updatable = false, precision = 14, scale = 2)
    private BigDecimal areaM2;

    @Column(columnDefinition = "geometry(Polygon,4326)", nullable = false)
    private Polygon geom;

    protected Zone() {}

    public Zone(UUID projectId) {
        super(projectId);
    }

    @Override
    public Polygon getGeom() {
        return geom;
    }

    @Override
    public void setGeom(Geometry geom) {
        this.geom = (Polygon) geom;
    }

    public ZoneType getZoneType() {
        return zoneType;
    }

    public void setZoneType(ZoneType zoneType) {
        this.zoneType = zoneType;
    }

    public Integer getHomesPassed() {
        return homesPassed;
    }

    public BigDecimal getAreaM2() {
        return areaM2;
    }
}
