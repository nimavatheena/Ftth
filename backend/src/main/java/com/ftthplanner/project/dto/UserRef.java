package com.ftthplanner.project.dto;

import java.util.UUID;

/** A user as shown next to a record (owner, assignee): just enough to display and select. */
public record UserRef(UUID id, String fullName) {}
