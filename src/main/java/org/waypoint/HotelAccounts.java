package org.waypoint;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.User;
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
        return jdbc.query("SELECT email, password_hash, role, enabled FROM hotel_accounts WHERE email = ?",
                        (row, index) -> User.withUsername(row.getString("email"))
                                .password(row.getString("password_hash")).roles(row.getString("role"))
                                .disabled(!row.getBoolean("enabled")).build(),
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
        addEnabled(email, password, "ADMIN");
        if (hotelName != null) {
            workspace.rename(hotelName);
        }
    }

    void addStaff(String email, String password, StaffRole role) {
        addEnabled(email, password, role == null ? "STAFF" : role.name());
    }

    void requestStaff(String email, String password, StaffRole role) {
        if (role == null) {
            throw new IllegalArgumentException("Choose a staff role.");
        }
        if (setupRequired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The hotel administrator must finish setup first.");
        }
        insert(email, password, role.name(), false);
    }

    List<AccountRequest> pendingRequests() {
        return jdbc.query("""
                SELECT email, role FROM hotel_accounts
                WHERE NOT enabled ORDER BY created_at, email
                """, (row, index) -> new AccountRequest(row.getString("email"), StaffRole.valueOf(row.getString("role"))));
    }

    void approve(String email) {
        int updated = jdbc.update("UPDATE hotel_accounts SET enabled = TRUE WHERE email = ? AND NOT enabled",
                normalize(email));
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "The account request is no longer pending.");
        }
    }

    private void addEnabled(String email, String password, String role) {
        if (insert(email, password, role, true) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That email already has an account.");
        }
    }

    private int insert(String email, String password, String role, boolean enabled) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("The password exceeds 72 bytes.");
        }
        return jdbc.update("""
                INSERT INTO hotel_accounts (email, password_hash, role, enabled) VALUES (?, ?, ?, ?)
                ON CONFLICT (email) DO NOTHING
                """, normalize(email), passwords.encode(password), role, enabled);
    }

    private static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    record AccountRequest(String email, StaffRole role) {}
}
