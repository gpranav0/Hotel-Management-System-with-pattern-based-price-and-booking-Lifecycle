package org.waypoint;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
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
    private final String workspaceName;

    HotelAuthApi(HotelAccounts accounts, @Value("${hotel.workspace-name:Hotel Management}") String workspaceName) {
        this.accounts = accounts;
        this.workspaceName = workspaceName.isBlank() ? "Hotel Management" : workspaceName.strip();
    }

    @GetMapping("/auth/bootstrap")
    Bootstrap bootstrap(CsrfToken csrf) {
        return new Bootstrap(accounts.setupRequired(), Token.from(csrf), workspaceName);
    }

    @PostMapping("/auth/setup")
    @ResponseStatus(HttpStatus.CREATED)
    void setup(@Valid @RequestBody Credentials credentials) {
        accounts.setup(credentials.email(), credentials.password());
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void requestAccount(@Valid @RequestBody StaffCredentials credentials) {
        accounts.requestStaff(credentials.email(), credentials.password(), credentials.role());
    }

    @GetMapping("/api/session")
    Session session(Authentication user, CsrfToken csrf) {
        String role = user.getAuthorities().iterator().next().getAuthority().substring("ROLE_".length());
        return new Session(user.getName(), role.equals("ADMIN"), role, Token.from(csrf));
    }

    @PostMapping("/api/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    void addStaff(@Valid @RequestBody StaffCredentials credentials) {
        accounts.addStaff(credentials.email(), credentials.password(), credentials.role());
    }

    @GetMapping("/api/accounts/requests")
    List<HotelAccounts.AccountRequest> pendingRequests() {
        return accounts.pendingRequests();
    }

    @PostMapping("/api/accounts/requests/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void approve(@Valid @RequestBody Approval approval) {
        accounts.approve(approval.email());
    }

    record Token(String headerName, String parameterName, String token) {
        static Token from(CsrfToken csrf) {
            return new Token(csrf.getHeaderName(), csrf.getParameterName(), csrf.getToken());
        }
    }
    record Bootstrap(boolean setupRequired, Token csrf, String workspaceName) {}
    record Session(String email, boolean admin, String role, Token csrf) {}
    record Credentials(@NotBlank @Email @Size(max = 254) String email,
                       @NotBlank @Size(min = 12, max = 72) String password) {}
    record StaffCredentials(@NotBlank @Email @Size(max = 254) String email,
                            @NotBlank @Size(min = 12, max = 72) String password,
                            HotelAccounts.StaffRole role) {}
    record Approval(@NotBlank @Email @Size(max = 254) String email) {}
}
