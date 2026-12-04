package org.waypoint;

import java.util.UUID;

import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.User;

final class HotelPrincipal extends User {
    private static final long serialVersionUID = 1L;
    private final String role;
    private final UUID hotelId;
    private final boolean platformAdmin;

    HotelPrincipal(String email, String passwordHash, String role, boolean enabled, UUID hotelId,
                   boolean platformAdmin) {
        super(email, passwordHash, enabled, true, true, true, AuthorityUtils.createAuthorityList(
                platformAdmin ? new String[] {"ROLE_ADMIN", "ROLE_SUPER_ADMIN"} : new String[] {"ROLE_" + role}));
        this.role = role;
        this.hotelId = hotelId;
        this.platformAdmin = platformAdmin;
    }

    String role() { return role; }
    UUID hotelId() { return hotelId; }
    boolean platformAdmin() { return platformAdmin; }
    boolean admin() { return platformAdmin || role.equals("ADMIN"); }
}
