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
@Table(name = "ducts")
public class Duct extends NetworkFeature {

    @Enumerated(EnumType.STRING)
    @Column(name = "duct_type", nullable = false, length = 20)
    private DuctType ductType;

    @Column(name = "diameter_mm")
    private Integer diameterMm;

    @Column(name = "sub_duct_count")
    private Integer subDuctCount;

    @Column(length = 30)
    private String material;

    @Column(name = "depth_m", precision = 5, scale = 2)
    private BigDecimal depthM;

    /** Geodesic length, maintained by the trg_ducts_length trigger. */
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

    protected Duct() {}

    public Duct(UUID projectId) {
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

    public DuctType getDuctType() {
        return ductType;
    }

    public void setDuctType(DuctType ductType) {
        this.ductType = ductType;
    }

    public Integer getDiameterMm() {
        return diameterMm;
    }

    public void setDiameterMm(Integer diameterMm) {
        this.diameterMm = diameterMm;
    }

    public Integer getSubDuctCount() {
        return subDuctCount;
    }

    public void setSubDuctCount(Integer subDuctCount) {
        this.subDuctCount = subDuctCount;
    }

    public String getMaterial() {
        return material;
    }

    public void setMaterial(String material) {
        this.material = material;
    }

    public BigDecimal getDepthM() {
        return depthM;
    }

    public void setDepthM(BigDecimal depthM) {
        this.depthM = depthM;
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
