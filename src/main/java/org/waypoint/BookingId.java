package org.waypoint;

public record BookingId(String value) {
    public BookingId {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("BookingId must be nonblank");
        }
    }
}
