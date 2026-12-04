package com.ftthplanner.system;

public record SystemInfoResponse(
        String application,
        String apiVersion,
        String postgresVersion,
        String postgisVersion,
        String schemaVersion) {}
