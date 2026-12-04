package com.ftthplanner.network;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ftthplanner.common.error.BadRequestException;
import com.ftthplanner.network.domain.AssetType;
import com.ftthplanner.network.domain.NetworkAsset;
import com.ftthplanner.network.dto.AssetAttributes;
import java.util.Locale;
import java.util.UUID;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.Point;
import org.springframework.stereotype.Component;

@Component
class AssetLayer implements LayerHandler<NetworkAsset, AssetAttributes> {

    private final NetworkAssetRepository repository;

    AssetLayer(NetworkAssetRepository repository) {
        this.repository = repository;
    }

    @Override
    public Layer layer() {
        return Layer.ASSETS;
    }

    @Override
    public FeatureRepository<NetworkAsset> repository() {
        return repository;
    }

    @Override
    public Class<AssetAttributes> attributesType() {
        return AssetAttributes.class;
    }

    @Override
    public Class<? extends Geometry> geometryType() {
        return Point.class;
    }

    @Override
    public NetworkAsset newEntity(UUID projectId) {
        return new NetworkAsset(projectId);
    }

    @Override
    public void apply(NetworkAsset e, AssetAttributes a) {
        boolean splitter = a.assetType() == AssetType.SPLITTER;
        if (a.splitterRatio() != null && !splitter) {
            throw new BadRequestException("splitterRatio applies to splitters only");
        }
        if (a.homesCount() != null && a.assetType() != AssetType.CUSTOMER) {
            throw new BadRequestException("homesCount applies to customer premises only");
        }
        e.setAssetType(a.assetType());
        e.setSplitterRatio(a.splitterRatio());
        // A 1:N splitter has N output ports unless stated otherwise.
        Integer capacity = a.capacity();
        if (capacity == null && splitter && a.splitterRatio() != null) {
            capacity = Integer.parseInt(a.splitterRatio().substring(2));
        }
        e.setCapacity(capacity);
        e.setHomesCount(a.homesCount());
        e.setAddress(Strings.blankToNull(a.address()));
    }

    @Override
    public void writeProperties(NetworkAsset e, ObjectNode p) {
        p.put("assetType", e.getAssetType().name());
        p.put("capacity", e.getCapacity());
        p.put("splitterRatio", e.getSplitterRatio());
        p.put("homesCount", e.getHomesCount());
        p.put("address", e.getAddress());
        p.put("parentAssetId", e.getParentAssetId() == null ? null : e.getParentAssetId().toString());
    }

    @Override
    public String describe(NetworkAsset e) {
        return e.getAssetType().name().replace('_', ' ').toLowerCase(Locale.ROOT);
    }
}
