
package com.example.banking_transaction_system.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

/**
 * Spring Security configuration.
 * - Session based login (no JWT): the security context is stored in the HTTP session.
 * - CSRF protection using a cookie (XSRF-TOKEN) that the frontend JS can read.
 * - Role based access: ADMIN can use banking/admin APIs, CUSTOMER can use /api/me/**.
 */
@Configuration
public class SecurityConfig {

    // BCrypt is used to hash and verify user passwords
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    // Stores the logged-in user's SecurityContext inside the HTTP session
    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    // Exposes the AuthenticationManager so AuthController can authenticate email/password logins
    @Bean
    public AuthenticationManager authenticationManager(
            AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }

    /**
     * Main security filter chain: CSRF, session handling, URL access rules
     * and custom 401/403 error responses.
     */
    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            SecurityContextRepository securityContextRepository)
            throws Exception {

        // CSRF token is kept in a cookie readable by JavaScript (sent back in the X-XSRF-TOKEN header)
        CookieCsrfTokenRepository csrfRepository =
                CookieCsrfTokenRepository.withHttpOnlyFalse();

        http
            .csrf(csrf -> csrf
                .csrfTokenRepository(csrfRepository)
                .csrfTokenRequestHandler(
                    new CsrfTokenRequestAttributeHandler()
                )
            )

            .securityContext(context -> context
                .securityContextRepository(securityContextRepository)
            )

            // Create session only when needed; change session id after login to prevent session fixation
            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                .sessionFixation(fixation -> fixation.changeSessionId())
            )

            .authorizeHttpRequests(auth -> auth

                // Public pages and resources.
                // "/" is handled by HomeController, which redirects to the right page for the user.
                .requestMatchers(
                    "/",
                    "/login.html",
                    "/signup.html",
                    "/css/**",
                    "/js/**",
                    "/favicon.ico",
                    "/api/auth/csrf",
                    "/api/auth/signup",
                    "/api/auth/login"
                ).permitAll()

                // Admin dashboard (file name is lower-case index.html; matchers are case-sensitive)
                .requestMatchers("/index.html").hasRole("ADMIN")

                // Customer dashboard and self-service APIs
                .requestMatchers("/customer-home.html").hasRole("CUSTOMER")
                .requestMatchers("/api/me/**").hasRole("CUSTOMER")

                // Admin-only banking APIs
                .requestMatchers(
                    "/api/customers/**",
                    "/api/accounts/**",
                    "/api/transactions/**",
                    "/api/audit/**",
                    "/api/failed-transactions/**",
                    "/api/reports/**",
                    "/api/performance/**"
                ).hasRole("ADMIN")

                // Authenticated user APIs
                .requestMatchers(
                    "/api/auth/me",
                    "/api/auth/logout"
                ).authenticated()

                .anyRequest().authenticated()
            )

            // Default login form, HTTP Basic and logout are disabled - custom /api/auth endpoints are used instead
            .formLogin(form -> form.disable())
            .httpBasic(basic -> basic.disable())
            .logout(logout -> logout.disable())

            // Return plain 401 (not logged in) / 403 (wrong role) instead of redirecting to a login page
            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint((request, response, exception) ->
                    response.sendError(
                        HttpStatus.UNAUTHORIZED.value(),
                        "Authentication required"
                    )
                )
                .accessDeniedHandler((request, response, exception) ->
                    response.sendError(
                        HttpStatus.FORBIDDEN.value(),
                        "Access denied"
                    )
                )
            );

        return http.build();
    }
}
