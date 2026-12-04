
package com.example.banking_transaction_system.controller;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import com.example.banking_transaction_system.dto.AuthResponse;
import com.example.banking_transaction_system.dto.LoginRequest;
import com.example.banking_transaction_system.dto.SignupRequest;
import com.example.banking_transaction_system.entity.AppUser;
import com.example.banking_transaction_system.service.AuthService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/**
 * Authentication REST API (/api/auth): CSRF token, signup, login, current user and logout.
 * Login is session based - after successful authentication the SecurityContext
 * is saved in the HTTP session so later requests are recognised.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository securityContextRepository;

    public AuthController(
            AuthService authService,
            AuthenticationManager authenticationManager,
            SecurityContextRepository securityContextRepository) {

        this.authService = authService;
        this.authenticationManager = authenticationManager;
        this.securityContextRepository = securityContextRepository;
    }

    // GET /api/auth/csrf - returns a CSRF token; also makes sure the XSRF-TOKEN cookie is set
    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken csrfToken) {
        return Map.of("token", csrfToken.getToken());
    }

    // POST /api/auth/signup - registers a new CUSTOMER user
    @PostMapping("/signup")
    public ResponseEntity<AuthResponse> signup(
            @Valid @RequestBody SignupRequest request) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(authService.signup(request));
    }

    // POST /api/auth/login - validates email/password and starts a logged-in session
    @PostMapping("/login")
    public AuthResponse login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse) {

        try {

            // Spring Security checks the credentials (via CustomUserDetailsService + BCrypt)
            Authentication authentication =
                authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(
                        request.email().trim(),
                        request.password()
                    )
                );

            // Store the authenticated user in a new SecurityContext ...
            SecurityContext context =
                    SecurityContextHolder.createEmptyContext();

            context.setAuthentication(authentication);

            SecurityContextHolder.setContext(context);

            // ... and persist it in the HTTP session so the user stays logged in
            securityContextRepository.saveContext(
                context,
                servletRequest,
                servletResponse
            );

            AppUser user = (AppUser) authentication.getPrincipal();

            return authService.currentUser(user);

        // Wrong email/password -> 401 Unauthorized
        } catch (BadCredentialsException exception) {

            throw new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Invalid email or password"
            );
        }
    }

    // GET /api/auth/me - details of the currently logged-in user (used by the UI to check role)
    @GetMapping("/me")
    public AuthResponse me(Authentication authentication) {

        AppUser user = (AppUser) authentication.getPrincipal();

        return authService.currentUser(user);
    }

    // POST /api/auth/logout - invalidates the session and clears the security context
    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication) {

        new SecurityContextLogoutHandler()
            .logout(request, response, authentication);

        return ResponseEntity.ok(
            Map.of("message", "Logged out successfully")
        );
    }
}
