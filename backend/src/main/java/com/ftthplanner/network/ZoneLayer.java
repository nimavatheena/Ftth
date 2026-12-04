package com.ftthplanner.network;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ftthplanner.network.domain.Zone;
import com.ftthplanner.network.dto.ZoneAttributes;
import java.util.Locale;
import java.util.UUID;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.Polygon;
import org.springframework.stereotype.Component;

@Component
class ZoneLayer implements LayerHandler<Zone, ZoneAttributes> {

    private final ZoneRepository repository;

    ZoneLayer(ZoneRepository repository) {
        this.repository = repository;
    }

    @Override
    public Layer layer() {
        return Layer.ZONES;
    }

    @Override
    public FeatureRepository<Zone> repository() {
        return repository;
    }

    @Override
    public Class<ZoneAttributes> attributesType() {
        return ZoneAttributes.class;
    }

    @Override
    public Class<? extends Geometry> geometryType() {
        return Polygon.class;
    }

    @Override
    public Zone newEntity(UUID projectId) {
        return new Zone(projectId);
    }

    @Override
    public void apply(Zone e, ZoneAttributes a) {
        e.setZoneType(a.zoneType());
    }

    @Override
    public void writeProperties(Zone e, ObjectNode p) {
        p.put("zoneType", e.getZoneType().name());
        p.put("homesPassed", e.getHomesPassed());
        p.put("areaM2", e.getAreaM2());
    }

    @Override
    public String describe(Zone e) {
        return e.getZoneType().name().replace('_', ' ').toLowerCase(Locale.ROOT);
    }
}
