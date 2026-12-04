package org.waypoint;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class HotelDesignTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-04T10:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.now(CLOCK);
    private static final Hotel.Role DESK = Hotel.Role.RECEPTIONIST;
    private static final Hotel.Stay STAY = new Hotel.Stay(TODAY, TODAY.plusDays(1));

    @TempDir
    Path directory;

    @Test
    void allocationPoliciesSatisfySameContract() {
        assertAllocationContract(RoomAllocator.LOWEST_CATEGORY);
        assertAllocationContract(RoomAllocator.LOWEST_NUMBER);
        assertThrows(AssertionError.class, () -> assertAllocationContract(
                candidates -> Optional.of(new Hotel.Room(999, Hotel.Type.SUITE))));
    }

    private static void assertAllocationContract(RoomAllocator allocator) {
        assertTrue(allocator.select(List.of()).isEmpty());
        Hotel.Room single = new Hotel.Room(302, Hotel.Type.SINGLE);
        Hotel.Room suite = new Hotel.Room(101, Hotel.Type.SUITE);
        List<Hotel.Room> candidates = List.of(single, suite);
        assertTrue(candidates.contains(allocator.select(candidates).orElseThrow()));
    }

    @Test
    void defaultBookingUsesCheapestEligibleCategoryAndWeekendPricing() {
        Hotel hotel = new Hotel(CLOCK);
        String email = registerGuest(hotel);
        Hotel.Reservation reservation = hotel.hold(DESK, "hold", email, Hotel.Type.SINGLE, STAY, 1,
                Hotel.RatePlan.FLEXIBLE, null);
        assertEquals(101, reservation.room());
        assertEquals(new Hotel.Quote(300_000, 0, 36_000, 336_000, 100_800), reservation.quote());
        assertThrows(IllegalArgumentException.class, () -> hotel.checkIn(DESK, reservation.id()));
        assertThrows(IllegalArgumentException.class, () -> new Hotel.Stay(TODAY, TODAY));
    }

    @Test
    void hotelUsesInjectedPoliciesForTheActualReservation() {
        Hotel.Quote fixedQuote = new Hotel.Quote(1_000, 0, 120, 1_120, 336);
        RoomAllocator lastEligible = candidates -> candidates.stream().reduce((first, last) -> last);
        Hotel hotel = new Hotel(CLOCK, lastEligible, (type, stay, today, coupon) -> fixedQuote);
        var available = hotel.available(Hotel.Type.SINGLE, STAY, 1);
        var reservation = hotel.hold(DESK, "hold", registerGuest(hotel), Hotel.Type.SINGLE, STAY, 1,
                Hotel.RatePlan.FLEXIBLE, null);

        assertEquals(available.get(available.size() - 1).number(), reservation.room());
        assertEquals(fixedQuote, reservation.quote());
    }

    @Test
    void webApiDependsOnTheTransactionContract() throws Exception {
        assertEquals(HotelTransactions.class, HotelApi.class.getDeclaredField("store").getType());
        assertTrue(HotelTransactions.class.isAssignableFrom(PostgresHotelStore.class));
    }

    @Test
    void retriesAfterLosingCommittedPaymentResponseDoNotChargeAgain() throws IOException {
        Path file = directory.resolve("hotel.bin");
        Hotel.Reservation booking;
        try (HotelStore store = new HotelStore(file)) {
            Hotel hotel = store.load(CLOCK);
            booking = hotel.hold(DESK, "hold", registerGuest(hotel), Hotel.Type.SINGLE, STAY, 1,
                    Hotel.RatePlan.FLEXIBLE, null);
            hotel.pay(DESK, booking.id(), "pay", List.of(booking.quote().deposit()));
            store.save(hotel);
            // Discard the result to model a response lost after the commit.
        }
        try (HotelStore store = new HotelStore(file)) {
            Hotel hotel = store.load(CLOCK);
            long deposit = booking.quote().deposit();
            assertEquals(deposit, hotel.pay(DESK, booking.id(), "pay", List.of(deposit)).paid());
            assertEquals(Hotel.Status.CONFIRMED, hotel.reservation(booking.id()).status());
            assertThrows(IllegalArgumentException.class,
                    () -> hotel.pay(DESK, booking.id(), "pay", List.of(deposit + 1)));
        }
    }

    private static String registerGuest(Hotel hotel) {
        return hotel.register(DESK, "guest@example.com", "Guest").email();
    }
}
