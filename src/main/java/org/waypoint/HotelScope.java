package org.waypoint;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class HotelScope {
    private static final String SELECTED_HOTEL = HotelScope.class.getName() + ".selectedHotel";
    private final HttpServletRequest request;
    private final HotelWorkspace workspace;

    HotelScope(HttpServletRequest request, HotelWorkspace workspace) {
        this.request = request;
        this.workspace = workspace;
    }

    HotelPrincipal principal() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof HotelPrincipal principal)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again to continue.");
        }
        return principal;
    }

    UUID hotelId() {
        HotelPrincipal principal = principal();
        UUID hotelId = principal.hotelId();
        var session = request.getSession(false);
        if (principal.platformAdmin() && session != null && session.getAttribute(SELECTED_HOTEL) instanceof UUID selected) {
            hotelId = selected;
        }
        String expectedHotel = request.getHeader("X-Hotel-Id");
        if (expectedHotel != null && !hotelId.toString().equals(expectedHotel)) {
            throw new ResponseStatusException(principal.platformAdmin() ? HttpStatus.CONFLICT : HttpStatus.FORBIDDEN,
                    "This request does not match your active hotel. Reload to continue.");
        }
        return hotelId;
    }

    void select(UUID hotelId) {
        if (!principal().platformAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the superuser can switch hotels.");
        }
        workspace.get(hotelId);
        request.getSession().setAttribute(SELECTED_HOTEL, hotelId);
    }
}
