package com.ftthplanner.network.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.Point;

@Entity
@Table(name = "network_assets")
public class NetworkAsset extends NetworkFeature {

    @Enumerated(EnumType.STRING)
    @Column(name = "asset_type", nullable = false, length = 20)
    private AssetType assetType;

    private Integer capacity;

    @Column(name = "splitter_ratio", length = 6)
    private String splitterRatio;

    @Column(name = "homes_count")
    private Integer homesCount;

    @Column(length = 255)
    private String address;

    /** Container this asset sits in (e.g. a splitter inside an FDT), maintained by NetworkMaintenance. */
    @Column(name = "parent_asset_id", insertable = false, updatable = false)
    private UUID parentAssetId;

    @Column(columnDefinition = "geometry(Point,4326)", nullable = false)
    private Point geom;

    protected NetworkAsset() {}

    public NetworkAsset(UUID projectId) {
        super(projectId);
    }

    @Override
    public Point getGeom() {
        return geom;
    }

    @Override
    public void setGeom(Geometry geom) {
        this.geom = (Point) geom;
    }

    public AssetType getAssetType() {
        return assetType;
    }

    public void setAssetType(AssetType assetType) {
        this.assetType = assetType;
    }

    public Integer getCapacity() {
        return capacity;
    }

    public void setCapacity(Integer capacity) {
        this.capacity = capacity;
    }

    public String getSplitterRatio() {
        return splitterRatio;
    }

    public void setSplitterRatio(String splitterRatio) {
        this.splitterRatio = splitterRatio;
    }

    public Integer getHomesCount() {
        return homesCount;
    }

    public void setHomesCount(Integer homesCount) {
        this.homesCount = homesCount;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public UUID getParentAssetId() {
        return parentAssetId;
    }
}
