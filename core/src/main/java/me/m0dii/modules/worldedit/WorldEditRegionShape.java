package me.m0dii.modules.worldedit;

enum WorldEditRegionShape {
    BOX,
    CIRCLE,
    CYLINDER,
    SPHERE,
    POLY,
    CONVEX;

    static WorldEditRegionShape fromName(String name) {
        if (name == null || name.isBlank()) {
            return BOX;
        }
        // Point shapes carry their points after a colon.
        int colon = name.indexOf(':');
        try {
            return WorldEditRegionShape.valueOf((colon < 0 ? name : name.substring(0, colon)).trim()
                    .toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return BOX;
        }
    }
}
