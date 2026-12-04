package com.ftthplanner.config;

import com.ftthplanner.common.geo.BoundingBoxConverter;
import org.springframework.context.annotation.Configuration;
import org.springframework.format.FormatterRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    /** Lets controllers declare {@code @RequestParam BoundingBox bbox} directly. */
    @Override
    public void addFormatters(FormatterRegistry registry) {
        registry.addConverter(new BoundingBoxConverter());
    }
}
