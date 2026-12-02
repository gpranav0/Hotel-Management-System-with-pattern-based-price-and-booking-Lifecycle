package org.waypoint;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

public enum SpotAllocationPolicy implements SpotAllocator {
    FIRST_AVAILABLE {
        @Override
        Optional<ParkingSpot> select(Stream<ParkingSpot> eligible) {
            return eligible.findFirst();
        }
    },
    LOWEST_SPOT_ID {
        @Override
        Optional<ParkingSpot> select(Stream<ParkingSpot> eligible) {
            return eligible.min(BY_ID);
        }
    },
    HIGHEST_SPOT_ID {
        @Override
        Optional<ParkingSpot> select(Stream<ParkingSpot> eligible) {
            return eligible.max(BY_ID);
        }
    };

    private static final Comparator<ParkingSpot> BY_ID =
            Comparator.comparing(spot -> spot.id().value());

    @Override
    public final Optional<ParkingSpot> allocateSpot(Vehicle vehicle, List<ParkingSpot> availableSpots) {
        Objects.requireNonNull(vehicle, "vehicle");
        List<ParkingSpot> snapshot = List.copyOf(availableSpots);
        return select(snapshot.stream().filter(spot -> spot.kind() == vehicle.kind()));
    }

    abstract Optional<ParkingSpot> select(Stream<ParkingSpot> eligible);
}
