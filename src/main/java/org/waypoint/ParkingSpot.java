package org.waypoint;

import java.util.Objects;

public record ParkingSpot(SpotId id, VehicleKind kind) {
    public ParkingSpot {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
    }
}
