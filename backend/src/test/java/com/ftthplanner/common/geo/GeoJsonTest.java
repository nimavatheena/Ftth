package com.ftthplanner.common.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ftthplanner.common.error.BadRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.Polygon;

class GeoJsonTest {

    private final ObjectMapper json = new ObjectMapper();

    private JsonNode parse(String s) throws Exception {
        return json.readTree(s);
    }

    @Test
    void polygonRoundTrip() throws Exception {
        String src = "{\"type\":\"Polygon\",\"coordinates\":[[[8.5,47.3],[8.6,47.3],[8.6,47.4],[8.5,47.4],[8.5,47.3]]]}";
        Polygon p = GeoJson.read(parse(src), Polygon.class, "boundary");
        assertThat(p.getSRID()).isEqualTo(4326);
        assertThat(p.getExteriorRing().getNumPoints()).isEqualTo(5);
        assertThat(GeoJson.write(p)).isEqualTo(parse(src));
    }

    @Test
    void pointAndLineString() throws Exception {
        Point pt = GeoJson.read(parse("{\"type\":\"Point\",\"coordinates\":[8.5,47.3]}"), Point.class, "geom");
        assertThat(pt.getX()).isEqualTo(8.5);
        LineString l = GeoJson.read(parse("{\"type\":\"LineString\",\"coordinates\":[[0,0],[1,1]]}"),
                LineString.class, "geom");
        assertThat(l.getNumPoints()).isEqualTo(2);
    }

    @Test
    void wrongTypeIsRejected() throws Exception {
        assertThatThrownBy(() -> GeoJson.read(parse("{\"type\":\"Point\",\"coordinates\":[0,0]}"), Polygon.class,
                "boundary"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("boundary must be a GeoJSON Polygon");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"type\":\"Polygon\",\"coordinates\":[[[0,0],[1,0],[1,1],[0,1]]]}",          // not closed
        "{\"type\":\"Polygon\",\"coordinates\":[[[0,0],[1,0],[0,0]]]}",                // too few positions
        "{\"type\":\"Polygon\",\"coordinates\":[[[0,0],[1,1],[1,0],[0,1],[0,0]]]}",    // bow-tie (self-intersecting)
        "{\"type\":\"Point\",\"coordinates\":[200,0]}",                                 // lon out of range
        "{\"type\":\"Point\",\"coordinates\":[\"a\",0]}",                               // not numbers
        "{\"type\":\"LineString\",\"coordinates\":[[0,0]]}",                            // 1 position
        "{\"type\":\"Circle\",\"coordinates\":[0,0]}",                                  // unknown type
        "{\"type\":\"Point\"}",                                                         // no coordinates
        "[1,2]"                                                                         // not an object
    })
    void invalidInputIsBadRequest(String src) throws Exception {
        JsonNode node = parse(src);
        assertThatThrownBy(() -> GeoJson.read(node, "geom")).isInstanceOf(BadRequestException.class);
    }
}
