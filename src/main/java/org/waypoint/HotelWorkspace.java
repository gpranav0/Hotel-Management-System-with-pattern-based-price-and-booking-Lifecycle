package org.waypoint;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
class HotelWorkspace {
    private final JdbcTemplate jdbc;
    private final String fallbackName;

    HotelWorkspace(JdbcTemplate jdbc, @Value("${hotel.workspace-name:Hotel Management}") String fallbackName) {
        this.jdbc = jdbc;
        this.fallbackName = fallbackName.isBlank() ? "Hotel Management" : fallbackName.strip();
    }

    String name() {
        return jdbc.query("SELECT name FROM hotel_workspace WHERE id = 1",
                (row, index) -> row.getString("name")).stream().findFirst().orElse(fallbackName);
    }

    String rename(String requestedName) {
        String name = requestedName.strip();
        if (name.isEmpty() || name.length() > 100) {
            throw new IllegalArgumentException("Enter a hotel name between 1 and 100 characters.");
        }
        jdbc.update("""
                INSERT INTO hotel_workspace (id, name) VALUES (1, ?)
                ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name
                """, name);
        return name;
    }
}
