package org.waypoint;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@FunctionalInterface
interface RoomAllocator {
    /**
     * Selects one room from a non-null snapshot of eligible, available rooms.
     * Returns empty exactly when the snapshot is empty and leaves it unchanged.
     */
    Optional<Hotel.Room> select(List<Hotel.Room> candidates);

    RoomAllocator LOWEST_CATEGORY = candidates -> candidates.stream()
            .min(Comparator.comparing(Hotel.Room::type).thenComparingInt(Hotel.Room::number));

    RoomAllocator LOWEST_NUMBER = candidates -> candidates.stream()
            .min(Comparator.comparingInt(Hotel.Room::number));
}
