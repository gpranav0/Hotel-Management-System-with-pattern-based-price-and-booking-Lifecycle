package org.waypoint;

import java.nio.charset.StandardCharsets;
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
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwords;

    HotelAccounts(JdbcTemplate jdbc, PasswordEncoder passwords) {
        this.jdbc = jdbc;
        this.passwords = passwords;
    }

    @Override
    public UserDetails loadUserByUsername(String email) {
        return jdbc.query("SELECT email, password_hash, role FROM hotel_accounts WHERE email = ?",
                        (row, index) -> User.withUsername(row.getString("email"))
                                .password(row.getString("password_hash")).roles(row.getString("role")).build(),
                        normalize(email))
                .stream().findFirst()
                .orElseThrow(() -> new UsernameNotFoundException("Account not found"));
    }

    boolean setupRequired() {
        return !Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM hotel_accounts)", Boolean.class));
    }

    @Transactional
    public void setup(String email, String password) {
        jdbc.execute("LOCK TABLE hotel_accounts IN SHARE ROW EXCLUSIVE MODE");
        if (!setupRequired()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Setup is already complete. Sign in instead.");
        }
        insert(email, password, "ADMIN");
    }

    void addStaff(String email, String password) {
        insert(email, password, "STAFF");
    }

    private void insert(String email, String password, String role) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("The password exceeds 72 bytes.");
        }
        int inserted = jdbc.update("""
                INSERT INTO hotel_accounts (email, password_hash, role) VALUES (?, ?, ?)
                ON CONFLICT (email) DO NOTHING
                """, normalize(email), passwords.encode(password), role);
        if (inserted == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That email already has an account.");
        }
    }

    private static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
