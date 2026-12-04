package com.ftthplanner.common.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ftthplanner.common.error.BadRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BoundingBoxTest {

    @Test
    void parsesValidBbox() {
        BoundingBox b = BoundingBox.parse(" 8.5, 47.3 ,8.6,47.4 ");
        assertThat(b).isEqualTo(new BoundingBox(8.5, 47.3, 8.6, 47.4));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "",                       // empty
        "1,2,3",                  // too few
        "1,2,3,4,5",              // too many
        "a,2,3,4",                // not a number
        "10,0,5,1",               // minx > maxx
        "0,10,1,5",               // miny > maxy
        "0,0,0,1",                // zero width
        "-181,0,0,1",             // lon out of range
        "0,-91,1,0",              // lat out of range
        "NaN,0,1,1"               // not finite
    })
    void rejectsInvalidBbox(String value) {
        assertThatThrownBy(() -> BoundingBox.parse(value)).isInstanceOf(BadRequestException.class);
    }
}
