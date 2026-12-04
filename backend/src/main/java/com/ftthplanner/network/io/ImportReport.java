package com.ftthplanner.network.io;

import java.util.List;
import java.util.Map;

/**
 * Result of an import (or dry run). Nothing is written unless {@code imported} is true; one
 * invalid feature blocks the whole file so a project never ends up half-imported.
 *
 * @param byLayer features per layer that are (or would be) created
 * @param errors  first {@value #MAX_ERRORS} problems, with the feature's position in the file
 */
public record ImportReport(
        String format,
        int featuresRead,
        Map<String, Integer> byLayer,
        List<ImportError> errors,
        int errorCount,
        boolean dryRun,
        boolean imported) {

    public static final int MAX_ERRORS = 100;

    public record ImportError(int index, String name, String message) {}
}
