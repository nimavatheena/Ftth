package com.ftthplanner.network;

import com.ftthplanner.common.error.NotFoundException;

/** The four editable network layers, addressed in URLs as /projects/{id}/{path}. */
public enum Layer {
    ASSETS("assets", "ASSET"),
    CABLES("cables", "CABLE"),
    DUCTS("ducts", "DUCT"),
    ZONES("zones", "ZONE");

    /** Regex for request mappings, kept next to the values it must match. */
    public static final String PATH_PATTERN = "assets|cables|ducts|zones";

    private final String path;
    private final String auditType;

    Layer(String path, String auditType) {
        this.path = path;
        this.auditType = auditType;
    }

    public String path() {
        return path;
    }

    /** entity_type in audit_log. */
    public String auditType() {
        return auditType;
    }

    public static Layer fromPath(String path) {
        for (Layer l : values()) {
            if (l.path.equals(path)) {
                return l;
            }
        }
        throw new NotFoundException("Layer", path);
    }
}
