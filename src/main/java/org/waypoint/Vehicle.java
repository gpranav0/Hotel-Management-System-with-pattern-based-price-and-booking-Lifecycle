package org.waypoint;

import java.util.Objects;

public record Vehicle(VehicleId id, VehicleKind kind) {
    public Vehicle {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
    }
}
