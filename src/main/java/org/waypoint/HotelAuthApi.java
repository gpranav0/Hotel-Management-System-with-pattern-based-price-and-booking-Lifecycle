package org.waypoint;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class HotelAuthApi {
    private final HotelAccounts accounts;
    private final HotelWorkspace workspace;
    private final HotelScope scope;

    HotelAuthApi(HotelAccounts accounts, HotelWorkspace workspace, HotelScope scope) {
        this.accounts = accounts;
        this.workspace = workspace;
        this.scope = scope;
    }

    @GetMapping("/auth/bootstrap")
    Bootstrap bootstrap(CsrfToken csrf) {
        return new Bootstrap(accounts.setupRequired(), Token.from(csrf), workspace.platformName());
    }

    @PostMapping("/auth/setup")
    @ResponseStatus(HttpStatus.CREATED)
    void setup(@Valid @RequestBody SetupCredentials credentials) {
        accounts.setup(credentials.email(), credentials.password(), credentials.hotelName());
    }

    @PostMapping("/auth/hotels")
    @ResponseStatus(HttpStatus.CREATED)
    void createHotel(@Valid @RequestBody SetupCredentials credentials) {
        accounts.createHotel(credentials.email(), credentials.password(), credentials.hotelName());
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void requestAccount(@Valid @RequestBody StaffCredentials credentials) {
        accounts.requestStaff(credentials.hotelCode(), credentials.email(), credentials.password(), credentials.role());
    }

    @GetMapping("/api/session")
    Session session(CsrfToken csrf) {
        HotelPrincipal user = scope.principal();
        HotelWorkspace.Property hotel = workspace.get(scope.hotelId());
        return new Session(user.getUsername(), user.admin(), user.role(), Token.from(csrf), hotel.name(), hotel.id(),
                user.admin() ? hotel.joinCode() : null, user.platformAdmin());
    }

    @GetMapping("/api/platform/hotels")
    List<HotelWorkspace.Property> hotels() {
        return workspace.list();
    }

    @PutMapping("/api/platform/hotels/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void selectHotel(@PathVariable UUID id) {
        scope.select(id);
    }

    @PutMapping("/api/workspace")
    WorkspaceName renameWorkspace(@Valid @RequestBody WorkspaceName request) {
        return new WorkspaceName(workspace.rename(scope.hotelId(), request.name()));
    }

    @PostMapping("/api/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    void addStaff(@Valid @RequestBody StaffCredentials credentials) {
        accounts.addStaff(scope.hotelId(), credentials.email(), credentials.password(), credentials.role());
    }

    @GetMapping("/api/accounts")
    List<HotelAccounts.AccountView> hotelAccounts() {
        return accounts.list(scope.hotelId());
    }

    @GetMapping("/api/accounts/requests")
    List<HotelAccounts.AccountRequest> pendingRequests() {
        return accounts.pendingRequests(scope.hotelId());
    }

    @PostMapping("/api/accounts/requests/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void approve(@Valid @RequestBody Approval approval) {
        accounts.approve(scope.hotelId(), approval.email());
    }

    record Token(String headerName, String parameterName, String token) {
        static Token from(CsrfToken csrf) {
            return new Token(csrf.getHeaderName(), csrf.getParameterName(), csrf.getToken());
        }
    }
    record Bootstrap(boolean setupRequired, Token csrf, String workspaceName) {}
    record Session(String email, boolean admin, String role, Token csrf, String workspaceName,
                   UUID hotelId, String hotelCode, boolean platformAdmin) {}
    record WorkspaceName(@NotBlank @Size(max = 100) String name) {}
    record SetupCredentials(@NotBlank @Email @Size(max = 254) String email,
                            @NotBlank @Size(min = 12, max = 72) String password,
                            @Size(max = 100) String hotelName) {}
    record StaffCredentials(@NotBlank @Email @Size(max = 254) String email,
                            @NotBlank @Size(min = 12, max = 72) String password,
                            HotelAccounts.StaffRole role, @Size(max = 12) String hotelCode) {}
    record Approval(@NotBlank @Email @Size(max = 254) String email) {}
}
