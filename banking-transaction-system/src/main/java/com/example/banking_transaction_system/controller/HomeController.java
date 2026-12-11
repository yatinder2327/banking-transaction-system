package com.example.banking_transaction_system.controller;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Handles the site root ("/").
 * Without this, Spring Boot would serve static/index.html (the admin dashboard)
 * as the welcome page. Instead, each visitor is sent to the page for their role:
 * ADMIN -> /index.html, CUSTOMER -> /customer-home.html, not logged in -> /login.html.
 */
@Controller
public class HomeController {

    @GetMapping("/")
    public String home(Authentication authentication) {
        if (authentication == null
                || authentication instanceof AnonymousAuthenticationToken
                || !authentication.isAuthenticated()) {
            return "redirect:/login.html";
        }

        boolean isAdmin = authentication.getAuthorities().stream()
            .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));

        return isAdmin ? "redirect:/index.html" : "redirect:/customer-home.html";
    }
}
