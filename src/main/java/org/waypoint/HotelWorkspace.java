package org.waypoint;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class HotelWorkspace {
    static final UUID INITIAL_HOTEL = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private final JdbcTemplate jdbc;
    private final String fallbackName;

    HotelWorkspace(JdbcTemplate jdbc, @Value("${hotel.workspace-name:Hotel Management}") String fallbackName) {
        this.jdbc = jdbc;
        this.fallbackName = fallbackName.isBlank() ? "Hotel Management" : fallbackName.strip();
    }

    String platformName() {
        return fallbackName;
    }

    Property get(UUID hotelId) {
        return hotels("WHERE id = ?", hotelId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found."));
    }

    List<Property> list() {
        return hotels("ORDER BY name NULLS FIRST, id");
    }

    private List<Property> hotels(String suffix, Object... args) {
        return jdbc.query("SELECT id, name, join_code FROM hotel_tenants " + suffix, (row, index) -> {
            String name = row.getString("name");
            return new Property(row.getObject("id", UUID.class), name == null ? fallbackName : name,
                    row.getString("join_code"));
        }, args);
    }

    UUID findByCode(String joinCode) {
        if (joinCode == null || joinCode.isBlank()) {
            throw new IllegalArgumentException("Enter the hotel code given to you by your administrator.");
        }
        return jdbc.query("SELECT id FROM hotel_tenants WHERE join_code = ?",
                        (row, index) -> row.getObject("id", UUID.class), joinCode.strip().toUpperCase(Locale.ROOT))
                .stream().findFirst()
                .orElseThrow(() -> new IllegalArgumentException("That hotel code was not found."));
    }

    UUID create(String requestedName) {
        UUID id = UUID.randomUUID();
        String code = id.toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
        jdbc.update("INSERT INTO hotel_tenants (id, name, join_code) VALUES (?, ?, ?)",
                id, validatedName(requestedName), code);
        jdbc.update("INSERT INTO hotel_tenant_state (hotel_id) VALUES (?)", id);
        return id;
    }

    String rename(UUID hotelId, String requestedName) {
        String name = validatedName(requestedName);
        if (jdbc.update("UPDATE hotel_tenants SET name = ? WHERE id = ?", name, hotelId) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found.");
        }
        return name;
    }

    private static String validatedName(String requestedName) {
        String name = requestedName.strip();
        if (name.isEmpty() || name.length() > 100) {
            throw new IllegalArgumentException("Enter a hotel name between 1 and 100 characters.");
        }
        return name;
    }

    record Property(UUID id, String name, String joinCode) {}
}
