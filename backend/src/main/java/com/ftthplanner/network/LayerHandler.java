package com.ftthplanner.network;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ftthplanner.network.domain.NetworkFeature;
import com.ftthplanner.network.dto.FeatureAttributes;
import java.util.UUID;
import org.locationtech.jts.geom.Geometry;

/**
 * Everything that differs between the four feature tables: entity, repository, geometry type,
 * attribute record and its rules. {@link FeatureService} does the rest generically.
 */
public interface LayerHandler<E extends NetworkFeature, A extends FeatureAttributes> {

    Layer layer();

    FeatureRepository<E> repository();

    Class<A> attributesType();

    Class<? extends Geometry> geometryType();

    E newEntity(UUID projectId);

    /** Copies the layer-specific attributes, enforcing cross-field rules (400 on violation). */
    void apply(E entity, A attributes);

    /** Writes the layer-specific attributes and computed values (length, area) into GeoJSON properties. */
    void writeProperties(E entity, ObjectNode properties);

    /** Human-readable type for audit summaries, e.g. "pole", "feeder cable". */
    String describe(E entity);
}
