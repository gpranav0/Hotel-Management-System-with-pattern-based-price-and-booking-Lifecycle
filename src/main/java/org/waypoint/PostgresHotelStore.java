package org.waypoint;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.Arrays;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class PostgresHotelStore implements HotelTransactions {
    private final JdbcTemplate jdbc;
    private final Clock clock;

    PostgresHotelStore(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @Transactional
    public <T> T operate(UUID hotelId, Function<Hotel, T> operation) {
        // Keep using the original row for the existing hotel, including during a rolling deploy.
        boolean initialHotel = HotelWorkspace.INITIAL_HOTEL.equals(hotelId);
        String row = initialHotel ? "hotel_state WHERE id = ?" : "hotel_tenant_state WHERE hotel_id = ?";
        Object key = initialHotel ? 1 : hotelId;
        byte[] previous = jdbc.queryForObject(
                "SELECT payload FROM " + row + " FOR UPDATE",
                (result, index) -> result.getBytes("payload"), key);
        try {
            Hotel hotel = previous == null ? new Hotel(clock)
                    : HotelSnapshot.read(new ByteArrayInputStream(previous), clock);
            T result = operation.apply(hotel);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            HotelSnapshot.write(hotel, output);
            byte[] updated = output.toByteArray();
            if (!Arrays.equals(previous, updated)) {
                jdbc.update(initialHotel
                                ? "UPDATE hotel_state SET payload = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?"
                                : "UPDATE hotel_tenant_state SET payload = ?, updated_at = CURRENT_TIMESTAMP WHERE hotel_id = ?",
                        updated, key);
            }
            return result;
        } catch (IOException error) {
            throw new UncheckedIOException("Could not read or write the hotel snapshot", error);
        }
    }
}
