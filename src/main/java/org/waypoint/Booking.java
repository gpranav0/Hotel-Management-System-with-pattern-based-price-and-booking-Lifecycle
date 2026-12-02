package org.waypoint;

import java.util.Objects;

public final class Booking {
    public enum Status { RESERVED, COMPLETED, CANCELLED }

    private final BookingId id;
    private final VehicleId vehicleId;
    private final SpotId spotId;
    private final Money fare;
    private Status status = Status.RESERVED;

    public Booking(BookingId id, Vehicle vehicle, ParkingSpot spot, Money fare) {
        this.id = Objects.requireNonNull(id, "id");
        this.fare = Objects.requireNonNull(fare, "fare");
        if (fare.minorUnits() < 0) {
            throw new IllegalArgumentException("Booking fare must be nonnegative");
        }
        if (vehicle.kind() != spot.kind()) {
            throw new IllegalArgumentException("Vehicle and spot kinds must match");
        }
        vehicleId = vehicle.id();
        spotId = spot.id();
    }

    public BookingId id() { return id; }
    public VehicleId vehicleId() { return vehicleId; }
    public SpotId spotId() { return spotId; }
    public Money fare() { return fare; }
    public Status status() { return status; }

    public void complete() {
        finish(Status.COMPLETED);
    }

    public void cancel() {
        finish(Status.CANCELLED);
    }

    private void finish(Status terminalStatus) {
        if (status != Status.RESERVED) {
            throw new IllegalStateException("Only a reserved booking can change status");
        }
        status = terminalStatus;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Booking booking && id.equals(booking.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }
}
