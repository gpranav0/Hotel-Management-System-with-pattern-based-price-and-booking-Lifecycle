package org.waypoint;

import java.util.Currency;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DomainTest {
    private static final Currency INR = Currency.getInstance("INR");
    private static final BookingId ID = new BookingId("B-1");
    private static final Vehicle CAR = new Vehicle(new VehicleId("V-1"), VehicleKind.CAR);
    private static final ParkingSpot SPOT = new ParkingSpot(new SpotId("S-1"), VehicleKind.CAR);
    private static final Money FARE = new Money(2500, INR);

    @Test
    void rejectsBlankIds() {
        assertThrows(IllegalArgumentException.class, () -> new BookingId(" "));
        assertThrows(IllegalArgumentException.class, () -> new VehicleId(""));
        assertThrows(IllegalArgumentException.class, () -> new SpotId("\t"));
    }

    @Test
    void rejectsInvalidBookings() {
        Vehicle bike = new Vehicle(new VehicleId("V-2"), VehicleKind.MOTORCYCLE);
        assertThrows(IllegalArgumentException.class, () -> new Booking(ID, bike, SPOT, FARE));
        assertThrows(IllegalArgumentException.class, () -> new Booking(ID, CAR, SPOT, new Money(-1, INR)));
    }

    @Test
    void terminalStatesCannotChange() {
        Booking completed = new Booking(ID, CAR, SPOT, FARE);
        assertEquals(Booking.Status.RESERVED, completed.status());
        completed.complete();
        assertThrows(IllegalStateException.class, completed::cancel);
        assertEquals(Booking.Status.COMPLETED, completed.status());

        Booking cancelled = new Booking(new BookingId("B-2"), CAR, SPOT, FARE);
        cancelled.cancel();
        assertThrows(IllegalStateException.class, cancelled::complete);
        assertEquals(Booking.Status.CANCELLED, cancelled.status());
    }

    @Test
    void bookingIdentitySurvivesStateChanges() {
        Booking booking = new Booking(ID, CAR, SPOT, FARE);
        Booking sameIdentity = new Booking(ID, CAR, SPOT, FARE);
        int originalHash = booking.hashCode();
        booking.complete();
        assertEquals(sameIdentity, booking);
        assertEquals(originalHash, booking.hashCode());
    }

    @Test
    void moneyUsesExactCurrencyAwareArithmetic() {
        assertEquals(new Money(5000, INR), FARE.plus(FARE));
        assertEquals(new Money(0, INR), FARE.minus(FARE));
        assertEquals(new Money(7500, INR), FARE.times(3));
        assertEquals(2500, FARE.minorUnits());
        assertThrows(IllegalArgumentException.class, () -> FARE.plus(new Money(1, Currency.getInstance("USD"))));
        assertThrows(ArithmeticException.class, () -> new Money(Long.MAX_VALUE, INR).plus(FARE));
    }
}
