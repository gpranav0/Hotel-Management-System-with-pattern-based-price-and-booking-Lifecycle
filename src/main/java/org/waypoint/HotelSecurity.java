package org.waypoint;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;

@Configuration
class HotelSecurity {
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    SecurityFilterChain hotelSecurityChain(HttpSecurity http) throws Exception {
        LoginUrlAuthenticationEntryPoint signIn = new LoginUrlAuthenticationEntryPoint("/login.html");
        return http.authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/login.html", "/login.js", "/hotel.css", "/hotel-lobby.webp",
                                "/auth/bootstrap", "/auth/setup", "/auth/register", "/auth/hotels").permitAll()
                        .requestMatchers("/api/session").authenticated()
                        .requestMatchers("/api/platform/**").hasRole("SUPER_ADMIN")
                        .requestMatchers("/api/accounts", "/api/accounts/**").hasRole("ADMIN")
                        .requestMatchers("/api/workspace").hasAnyRole("ADMIN", "MANAGER")
                        .requestMatchers("/api/housekeeping", "/api/housekeeping/**")
                                .hasAnyRole("ADMIN", "STAFF", "MANAGER", "HOUSEKEEPER")
                        .requestMatchers("/api/reports", "/api/audit", "/api/rooms/*/maintenance")
                                .hasAnyRole("ADMIN", "STAFF", "MANAGER")
                        .requestMatchers("/api/**").hasAnyRole("ADMIN", "STAFF", "MANAGER", "FRONT_DESK")
                        .anyRequest().authenticated())
                .exceptionHandling(errors -> errors.authenticationEntryPoint((request, response, failure) -> {
                    if (request.getServletPath().startsWith("/api/")) {
                        response.setStatus(HttpStatus.UNAUTHORIZED.value());
                    } else {
                        signIn.commence(request, response, failure);
                    }
                }))
                .formLogin(form -> form.loginPage("/login.html").loginProcessingUrl("/auth/login")
                        .usernameParameter("email").defaultSuccessUrl("/", true)
                        .failureUrl("/login.html?error").permitAll())
                .logout(logout -> logout.logoutUrl("/auth/logout").logoutSuccessUrl("/login.html?logout")
                        .deleteCookies("JSESSIONID"))
                .build();
    }
}
