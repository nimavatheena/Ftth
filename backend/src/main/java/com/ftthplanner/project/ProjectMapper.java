package com.ftthplanner.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.ftthplanner.common.geo.GeoJson;
import com.ftthplanner.project.dto.ProjectResponse;
import com.ftthplanner.project.dto.UserRef;
import com.ftthplanner.user.User;
import org.locationtech.jts.geom.Polygon;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface ProjectMapper {

    @Mapping(target = "id", source = "project.id")
    @Mapping(target = "version", source = "project.version")
    @Mapping(target = "createdAt", source = "project.createdAt")
    @Mapping(target = "updatedAt", source = "project.updatedAt")
    @Mapping(target = "canEdit", source = "canEdit")
    @Mapping(target = "canDelete", source = "canDelete")
    ProjectResponse toResponse(Project project, boolean canEdit, boolean canDelete);

    default UserRef toRef(User user) {
        return user == null ? null : new UserRef(user.getId(), user.getFullName());
    }

    default JsonNode toGeoJson(Polygon polygon) {
        return GeoJson.write(polygon);
    }
}
