package com.ftthplanner.user;

import com.ftthplanner.user.dto.UserResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface UserMapper {

    @Mapping(target = "organizationId", source = "organization.id")
    @Mapping(target = "organizationName", source = "organization.name")
    @Mapping(target = "roles", expression = "java(user.roleNames())")
    UserResponse toResponse(User user);
}
