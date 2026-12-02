package org.waypoint;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.*;

class SpotAllocatorContractTest {
    private static final Vehicle CAR = new Vehicle(new VehicleId("V-1"), VehicleKind.CAR);
    private static final ParkingSpot BIKE_SPOT = spot("A", VehicleKind.MOTORCYCLE);
    private static final ParkingSpot MIDDLE = spot("M", VehicleKind.CAR);
    private static final ParkingSpot LOW = spot("B", VehicleKind.CAR);
    private static final ParkingSpot HIGH = spot("Z", VehicleKind.CAR);
    private static final List<ParkingSpot> AVAILABLE = List.of(BIKE_SPOT, MIDDLE, LOW, HIGH);

    @ParameterizedTest
    @EnumSource(SpotAllocationPolicy.class)
    void satisfiesSharedContract(SpotAllocationPolicy allocator) {
        assertContract(allocator);
    }

    @Test
    void sharedContractCatchesAllocatorThatIgnoresCompatibility() {
        SpotAllocator broken = (vehicle, available) -> available.stream().findFirst();
        assertThrows(AssertionError.class, () -> assertContract(broken));
    }

    @Test
    void policiesChooseDifferentSpotsFromTheSameSnapshot() {
        assertEquals(Optional.of(MIDDLE), SpotAllocationPolicy.FIRST_AVAILABLE.allocateSpot(CAR, AVAILABLE));
        assertEquals(Optional.of(LOW), SpotAllocationPolicy.LOWEST_SPOT_ID.allocateSpot(CAR, AVAILABLE));
        assertEquals(Optional.of(HIGH), SpotAllocationPolicy.HIGHEST_SPOT_ID.allocateSpot(CAR, AVAILABLE));
    }

    private static void assertContract(SpotAllocator allocator) {
        List<ParkingSpot> mutable = new ArrayList<>(AVAILABLE);
        Optional<ParkingSpot> result = allocator.allocateSpot(CAR, mutable);
        assertTrue(result.isPresent());
        ParkingSpot selected = result.orElseThrow();
        assertTrue(AVAILABLE.contains(selected));
        assertEquals(CAR.kind(), selected.kind());
        assertEquals(AVAILABLE, mutable);
        assertEquals(Optional.empty(), allocator.allocateSpot(CAR, List.of()));
        assertEquals(Optional.empty(), allocator.allocateSpot(CAR, List.of(BIKE_SPOT)));
        assertThrows(NullPointerException.class, () -> allocator.allocateSpot(null, AVAILABLE));
        assertThrows(NullPointerException.class, () -> allocator.allocateSpot(CAR, null));
        assertThrows(NullPointerException.class, () -> allocator.allocateSpot(CAR, Arrays.asList(LOW, null)));
    }

    private static ParkingSpot spot(String id, VehicleKind kind) {
        return new ParkingSpot(new SpotId(id), kind);
    }
}
