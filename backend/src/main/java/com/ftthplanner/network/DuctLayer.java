package com.ftthplanner.network;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ftthplanner.network.domain.Duct;
import com.ftthplanner.network.dto.DuctAttributes;
import java.util.Locale;
import java.util.UUID;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.LineString;
import org.springframework.stereotype.Component;

@Component
class DuctLayer implements LayerHandler<Duct, DuctAttributes> {

    private final DuctRepository repository;

    DuctLayer(DuctRepository repository) {
        this.repository = repository;
    }

    @Override
    public Layer layer() {
        return Layer.DUCTS;
    }

    @Override
    public FeatureRepository<Duct> repository() {
        return repository;
    }

    @Override
    public Class<DuctAttributes> attributesType() {
        return DuctAttributes.class;
    }

    @Override
    public Class<? extends Geometry> geometryType() {
        return LineString.class;
    }

    @Override
    public Duct newEntity(UUID projectId) {
        return new Duct(projectId);
    }

    @Override
    public void apply(Duct e, DuctAttributes a) {
        e.setDuctType(a.ductType());
        e.setDiameterMm(a.diameterMm());
        e.setSubDuctCount(a.subDuctCount());
        e.setMaterial(Strings.blankToNull(a.material()));
        e.setDepthM(a.depthM());
    }

    @Override
    public void writeProperties(Duct e, ObjectNode p) {
        p.put("ductType", e.getDuctType().name());
        p.put("diameterMm", e.getDiameterMm());
        p.put("subDuctCount", e.getSubDuctCount());
        p.put("material", e.getMaterial());
        p.put("depthM", e.getDepthM());
        p.put("lengthM", e.getLengthM());
        p.put("fromAssetId", e.getFromAssetId() == null ? null : e.getFromAssetId().toString());
        p.put("toAssetId", e.getToAssetId() == null ? null : e.getToAssetId().toString());
    }

    @Override
    public String describe(Duct e) {
        return e.getDuctType().name().toLowerCase(Locale.ROOT);
    }
}
