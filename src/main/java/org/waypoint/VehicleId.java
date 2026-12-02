package org.waypoint;

public record VehicleId(String value) {
    public VehicleId {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("VehicleId must be nonblank");
        }
    }
}
