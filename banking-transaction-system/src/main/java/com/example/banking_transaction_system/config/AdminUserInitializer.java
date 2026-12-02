
package com.example.banking_transaction_system.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.example.banking_transaction_system.entity.AppUser;
import com.example.banking_transaction_system.enums.UserRole;
import com.example.banking_transaction_system.repository.AppUserRepository;

@Component
public class AdminUserInitializer implements CommandLineRunner {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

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

    @Override
    public void run(String... args) {

        if (adminName.isBlank()
                || adminEmail.isBlank()
                || adminPassword.isBlank()) {

            System.out.println(
                "Admin initialization skipped. Configure BANK_ADMIN variables."
            );

            return;
        }

        if (adminPassword.length() < 12) {
            throw new IllegalStateException(
                "Admin password must contain at least 12 characters."
            );
        }

        if (userRepository.existsByEmailIgnoreCase(adminEmail.trim())) {
            System.out.println("Admin account already exists.");
            return;
        }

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
