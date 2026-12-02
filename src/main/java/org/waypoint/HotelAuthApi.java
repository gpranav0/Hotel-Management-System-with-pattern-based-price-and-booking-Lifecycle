package org.waypoint;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class HotelAuthApi {
    private final HotelAccounts accounts;

    HotelAuthApi(HotelAccounts accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/auth/bootstrap")
    Bootstrap bootstrap(CsrfToken csrf) {
        return new Bootstrap(accounts.setupRequired(), Token.from(csrf));
    }

    @PostMapping("/auth/setup")
    @ResponseStatus(HttpStatus.CREATED)
    void setup(@Valid @RequestBody Credentials credentials) {
        accounts.setup(credentials.email(), credentials.password());
    }

    @GetMapping("/api/session")
    Session session(Authentication user, CsrfToken csrf) {
        boolean admin = user.getAuthorities().stream().anyMatch(role -> role.getAuthority().equals("ROLE_ADMIN"));
        return new Session(user.getName(), admin, Token.from(csrf));
    }

    @PostMapping("/api/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    void addStaff(@Valid @RequestBody Credentials credentials) {
        accounts.addStaff(credentials.email(), credentials.password());
    }

    record Token(String headerName, String parameterName, String token) {
        static Token from(CsrfToken csrf) {
            return new Token(csrf.getHeaderName(), csrf.getParameterName(), csrf.getToken());
        }
    }
    record Bootstrap(boolean setupRequired, Token csrf) {}
    record Session(String email, boolean admin, Token csrf) {}
    record Credentials(@NotBlank @Email @Size(max = 254) String email,
                       @NotBlank @Size(min = 12, max = 72) String password) {}
}
