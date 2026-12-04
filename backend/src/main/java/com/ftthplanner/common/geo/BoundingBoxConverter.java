package com.ftthplanner.common.geo;

import org.springframework.core.convert.converter.Converter;

public class BoundingBoxConverter implements Converter<String, BoundingBox> {

    @Override
    public BoundingBox convert(String source) {
        return BoundingBox.parse(source);
    }
}
