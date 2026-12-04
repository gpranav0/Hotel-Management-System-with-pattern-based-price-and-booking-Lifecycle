package org.waypoint;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HotelStoreTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-02T12:00:00Z"), ZoneOffset.UTC);
    private static final Hotel.Role DESK = Hotel.Role.RECEPTIONIST;

    @TempDir
    Path directory;

    @Test
    void restoresBookingPaymentAndIdempotencyAcrossSessions() throws IOException {
        Path path = directory.resolve("hotel.bin");
        LocalDate today = LocalDate.now(CLOCK);
        Hotel.Stay stay = new Hotel.Stay(today, today.plusDays(1));
        int id;
        long deposit;
        try (HotelStore store = new HotelStore(path)) {
            Hotel hotel = store.load(CLOCK);
            String email = hotel.register(DESK, "guest@example.com", "Guest").email();
            Hotel.Reservation booking = hotel.hold(DESK, "booking", email, Hotel.Type.DOUBLE,
                    stay, 2, Hotel.RatePlan.FLEXIBLE, "");
            id = booking.id();
            deposit = booking.quote().deposit();
            hotel.pay(DESK, id, "payment", List.of(deposit));
            store.save(hotel);
            // Ignore the response to model a retry after the payment was saved.
        }
        try (HotelStore store = new HotelStore(path)) {
            Hotel restored = store.load(CLOCK);
            assertEquals(Hotel.Status.CONFIRMED, restored.reservation(id).status());
            assertEquals(deposit, restored.pay(DESK, id, "payment", List.of(deposit)).paid());
            assertThrows(IllegalArgumentException.class,
                    () -> restored.pay(DESK, id, "payment", List.of(deposit + 1)));
        }
    }

    @Test
    void preservesCorruptFileAndRejectsAnotherWriter() throws IOException {
        Path path = directory.resolve("hotel.bin");
        Files.writeString(path, "corrupt");
        try (HotelStore store = new HotelStore(path)) {
            assertThrows(IOException.class, () -> store.load(CLOCK));
            assertThrows(IOException.class, () -> new HotelStore(path));
        }
        assertEquals("corrupt", Files.readString(path));
    }
}
