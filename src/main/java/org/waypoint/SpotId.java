package org.waypoint;

public record SpotId(String value) {
    public SpotId {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("SpotId must be nonblank");
        }
    }
}
