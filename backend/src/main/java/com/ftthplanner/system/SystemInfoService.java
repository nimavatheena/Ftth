package com.ftthplanner.system;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SystemInfoService {

    private final JdbcTemplate jdbc;
    private final String appName;

    public SystemInfoService(JdbcTemplate jdbc, @Value("${spring.application.name}") String appName) {
        this.jdbc = jdbc;
        this.appName = appName;
    }

    @Transactional(readOnly = true)
    public SystemInfoResponse info() {
        String pg = jdbc.queryForObject("SHOW server_version", String.class);
        String postgis = jdbc.queryForObject("SELECT postgis_lib_version()", String.class);
        String schema = jdbc.queryForObject(
                "SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank DESC LIMIT 1",
                String.class);
        return new SystemInfoResponse(appName, "v1", pg, postgis, schema);
    }
}
