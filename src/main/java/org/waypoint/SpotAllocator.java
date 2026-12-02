package org.waypoint;

import java.util.List;
import java.util.Optional;

@FunctionalInterface
public interface SpotAllocator {
    /**
     * Selects a compatible parking spot from the caller's availability snapshot.
     * The result contains a supplied spot whose kind matches the vehicle, or is
     * empty exactly when the snapshot contains no compatible spots.
     * The allocator leaves the snapshot unchanged. The caller owns reservations
     * and must confirm availability when committing a booking.
     *
     * @param vehicle vehicle requiring a spot
     * @param availableSpots current availability in caller-defined order
     * @return the selected spot, if any
     * @throws NullPointerException if either argument or any list entry is null
     */
    Optional<ParkingSpot> allocateSpot(Vehicle vehicle, List<ParkingSpot> availableSpots);
}
