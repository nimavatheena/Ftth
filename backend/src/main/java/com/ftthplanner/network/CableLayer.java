package com.ftthplanner.network;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ftthplanner.network.domain.Cable;
import com.ftthplanner.network.dto.CableAttributes;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.UUID;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.LineString;
import org.springframework.stereotype.Component;

@Component
class CableLayer implements LayerHandler<Cable, CableAttributes> {

    static final String DEFAULT_FIBER_TYPE = "G.652D";

    private final CableRepository repository;

    CableLayer(CableRepository repository) {
        this.repository = repository;
    }

    @Override
    public Layer layer() {
        return Layer.CABLES;
    }

    @Override
    public FeatureRepository<Cable> repository() {
        return repository;
    }

    @Override
    public Class<CableAttributes> attributesType() {
        return CableAttributes.class;
    }

    @Override
    public Class<? extends Geometry> geometryType() {
        return LineString.class;
    }

    @Override
    public Cable newEntity(UUID projectId) {
        return new Cable(projectId);
    }

    @Override
    public void apply(Cable e, CableAttributes a) {
        e.setCableType(a.cableType());
        e.setCoreCount(a.coreCount());
        String fiber = Strings.blankToNull(a.fiberType());
        e.setFiberType(fiber == null ? DEFAULT_FIBER_TYPE : fiber);
        e.setInstallation(a.installation());
        e.setSlackM(a.slackM() == null ? BigDecimal.ZERO : a.slackM());
    }

    @Override
    public void writeProperties(Cable e, ObjectNode p) {
        p.put("cableType", e.getCableType().name());
        p.put("coreCount", e.getCoreCount());
        p.put("fiberType", e.getFiberType());
        p.put("installation", e.getInstallation() == null ? null : e.getInstallation().name());
        p.put("slackM", e.getSlackM());
        p.put("lengthM", e.getLengthM());
        p.put("fromAssetId", e.getFromAssetId() == null ? null : e.getFromAssetId().toString());
        p.put("toAssetId", e.getToAssetId() == null ? null : e.getToAssetId().toString());
    }

    @Override
    public String describe(Cable e) {
        return e.getCableType().name().toLowerCase(Locale.ROOT) + " cable";
    }
}
