package org.waypoint;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class HotelAccounts implements UserDetailsService {
    enum StaffRole {
        FRONT_DESK, HOUSEKEEPER, MANAGER
    }

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwords;
    private final HotelWorkspace workspace;

    HotelAccounts(JdbcTemplate jdbc, PasswordEncoder passwords, HotelWorkspace workspace) {
        this.jdbc = jdbc;
        this.passwords = passwords;
        this.workspace = workspace;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        return jdbc.query("""
                        SELECT email, password_hash, role, enabled, hotel_id, platform_admin
                        FROM hotel_accounts WHERE email = ?
                        """, (row, index) -> new HotelPrincipal(row.getString("email"),
                                row.getString("password_hash"), row.getString("role"), row.getBoolean("enabled"),
                                row.getObject("hotel_id", UUID.class), row.getBoolean("platform_admin")),
                        normalize(email))
                .stream().findFirst()
                .orElseThrow(() -> new UsernameNotFoundException("Account not found"));
    }

    boolean setupRequired() {
        return !Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM hotel_accounts)", Boolean.class));
    }

    @Transactional
    public void setup(String email, String password, String hotelName) {
        jdbc.execute("LOCK TABLE hotel_accounts IN SHARE ROW EXCLUSIVE MODE");
        if (!setupRequired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Setup is already complete. Sign in instead.");
        }
        addEnabled(HotelWorkspace.INITIAL_HOTEL, email, password, "ADMIN", true);
        if (hotelName != null) {
            workspace.rename(HotelWorkspace.INITIAL_HOTEL, hotelName);
        }
    }

    @Transactional
    public void createHotel(String email, String password, String hotelName) {
        requirePlatformSetup();
        if (hotelName == null) {
            throw new IllegalArgumentException("Enter a hotel name.");
        }
        UUID hotelId = workspace.create(hotelName);
        addEnabled(hotelId, email, password, "ADMIN", false);
    }

    void addStaff(UUID hotelId, String email, String password, StaffRole role) {
        addEnabled(hotelId, email, password, role == null ? "STAFF" : role.name(), false);
    }

    void requestStaff(String joinCode, String email, String password, StaffRole role) {
        if (role == null) {
            throw new IllegalArgumentException("Choose a staff role.");
        }
        requirePlatformSetup();
        insert(workspace.findByCode(joinCode), email, password, role.name(), false, false);
    }

    private void requirePlatformSetup() {
        if (setupRequired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The platform administrator must finish setup first.");
        }
    }

    List<AccountRequest> pendingRequests(UUID hotelId) {
        return jdbc.query("""
                SELECT email, role FROM hotel_accounts
                WHERE hotel_id = ? AND NOT enabled ORDER BY created_at, email
                """, (row, index) -> new AccountRequest(row.getString("email"), StaffRole.valueOf(row.getString("role"))),
                hotelId);
    }

    List<AccountView> list(UUID hotelId) {
        return jdbc.query("""
                SELECT email, role, enabled, platform_admin FROM hotel_accounts WHERE hotel_id = ? ORDER BY email
                """, (row, index) -> new AccountView(row.getString("email"), row.getString("role"),
                row.getBoolean("enabled"), row.getBoolean("platform_admin")), hotelId);
    }

    void approve(UUID hotelId, String email) {
        int updated = jdbc.update("UPDATE hotel_accounts SET enabled = TRUE WHERE hotel_id = ? AND email = ? AND NOT enabled",
                hotelId, normalize(email));
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "The account request is no longer pending.");
        }
    }

    private void addEnabled(UUID hotelId, String email, String password, String role, boolean platformAdmin) {
        if (insert(hotelId, email, password, role, true, platformAdmin) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That email already has an account.");
        }
    }

    private int insert(UUID hotelId, String email, String password, String role, boolean enabled, boolean platformAdmin) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("The password exceeds 72 bytes.");
        }
        return jdbc.update("""
                INSERT INTO hotel_accounts (hotel_id, email, password_hash, role, enabled, platform_admin)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (email) DO NOTHING
                """, hotelId, normalize(email), passwords.encode(password), role, enabled, platformAdmin);
    }

    private static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    record AccountRequest(String email, StaffRole role) {}
    record AccountView(String email, String role, boolean enabled, boolean platformAdmin) {}
}
