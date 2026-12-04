
package com.example.banking_transaction_system.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.example.banking_transaction_system.entity.AppUser;
import com.example.banking_transaction_system.enums.UserRole;
import com.example.banking_transaction_system.repository.AppUserRepository;

/**
 * Runs once at application startup and creates the first ADMIN user.
 * Admin details are read from properties (app.admin.name / email / password),
 * which are normally supplied through BANK_ADMIN_* environment variables.
 * If the values are missing, or the admin already exists, nothing is created.
 */
@Component
public class AdminUserInitializer implements CommandLineRunner {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    // Admin details injected from application.properties (empty if not configured)
    @Value("${app.admin.name:}")
    private String adminName;

    @Value("${app.admin.email:}")
    private String adminEmail;

    @Value("${app.admin.password:}")
    private String adminPassword;

    public AdminUserInitializer(
            AppUserRepository userRepository,
            PasswordEncoder passwordEncoder) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * Creates the admin account if all details are configured and it does not exist yet.
     */
    @Override
    public void run(String... args) {

        // Skip creation when admin credentials are not configured
        if (adminName.isBlank()
                || adminEmail.isBlank()
                || adminPassword.isBlank()) {

            System.out.println(
                "Admin initialization skipped. Configure BANK_ADMIN variables."
            );

            return;
        }

        // Enforce a minimum password length for the admin account
        if (adminPassword.length() < 12) {
            throw new IllegalStateException(
                "Admin password must contain at least 12 characters."
            );
        }

        // Do not create a duplicate admin if the email is already registered
        if (userRepository.existsByEmailIgnoreCase(adminEmail.trim())) {
            System.out.println("Admin account already exists.");
            return;
        }

        // Build the admin user; password is stored as a BCrypt hash, never in plain text
        AppUser admin = new AppUser();

        admin.setFullName(adminName.trim());

        admin.setEmail(adminEmail.trim().toLowerCase());

        admin.setPassword(
            passwordEncoder.encode(adminPassword)
        );

        admin.setRole(UserRole.ADMIN);

        userRepository.save(admin);

        System.out.println("Initial ADMIN account created successfully.");
    }
}
