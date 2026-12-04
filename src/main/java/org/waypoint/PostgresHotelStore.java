package org.waypoint;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.Arrays;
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
    public <T> T operate(Function<Hotel, T> operation) {
        byte[] previous = jdbc.queryForObject(
                "SELECT payload FROM hotel_state WHERE id = 1 FOR UPDATE",
                (row, index) -> row.getBytes("payload"));
        try {
            Hotel hotel = previous == null ? new Hotel(clock)
                    : HotelSnapshot.read(new ByteArrayInputStream(previous), clock);
            T result = operation.apply(hotel);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            HotelSnapshot.write(hotel, output);
            byte[] updated = output.toByteArray();
            if (!Arrays.equals(previous, updated)) {
                jdbc.update("UPDATE hotel_state SET payload = ?, updated_at = CURRENT_TIMESTAMP WHERE id = 1", updated);
            }
            return result;
        } catch (IOException error) {
            throw new UncheckedIOException("Could not read or write the hotel snapshot", error);
        }
    }
}
