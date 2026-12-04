package org.waypoint;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class HotelAuthApi {
    private final HotelAccounts accounts;
    private final HotelWorkspace workspace;

    HotelAuthApi(HotelAccounts accounts, HotelWorkspace workspace) {
        this.accounts = accounts;
        this.workspace = workspace;
    }

    @GetMapping("/auth/bootstrap")
    Bootstrap bootstrap(CsrfToken csrf) {
        return new Bootstrap(accounts.setupRequired(), Token.from(csrf), workspace.name());
    }

    @PostMapping("/auth/setup")
    @ResponseStatus(HttpStatus.CREATED)
    void setup(@Valid @RequestBody SetupCredentials credentials) {
        accounts.setup(credentials.email(), credentials.password(), credentials.hotelName());
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void requestAccount(@Valid @RequestBody StaffCredentials credentials) {
        accounts.requestStaff(credentials.email(), credentials.password(), credentials.role());
    }

    @GetMapping("/api/session")
    Session session(Authentication user, CsrfToken csrf) {
        String role = user.getAuthorities().iterator().next().getAuthority().substring("ROLE_".length());
        return new Session(user.getName(), role.equals("ADMIN"), role, Token.from(csrf), workspace.name());
    }

    @PutMapping("/api/workspace")
    WorkspaceName renameWorkspace(@Valid @RequestBody WorkspaceName request) {
        return new WorkspaceName(workspace.rename(request.name()));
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
    record Session(String email, boolean admin, String role, Token csrf, String workspaceName) {}
    record WorkspaceName(@NotBlank @Size(max = 100) String name) {}
    record SetupCredentials(@NotBlank @Email @Size(max = 254) String email,
                            @NotBlank @Size(min = 12, max = 72) String password,
                            @Size(max = 100) String hotelName) {}
    record StaffCredentials(@NotBlank @Email @Size(max = 254) String email,
                            @NotBlank @Size(min = 12, max = 72) String password,
                            HotelAccounts.StaffRole role) {}
    record Approval(@NotBlank @Email @Size(max = 254) String email) {}
}
