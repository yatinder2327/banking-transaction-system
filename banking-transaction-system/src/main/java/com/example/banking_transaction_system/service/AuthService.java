package com.example.banking_transaction_system.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.example.banking_transaction_system.dto.AuthResponse;
import com.example.banking_transaction_system.dto.SignupRequest;
import com.example.banking_transaction_system.entity.AppUser;
import com.example.banking_transaction_system.entity.Customer;
import com.example.banking_transaction_system.enums.UserRole;
import com.example.banking_transaction_system.repository.AppUserRepository;
import com.example.banking_transaction_system.repository.CustomerRepository;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final AppUserRepository userRepository;
    private final CustomerRepository customerRepository;
    private final PasswordEncoder passwordEncoder;

    public AuthService(
            AppUserRepository userRepository,
            CustomerRepository customerRepository,
            PasswordEncoder passwordEncoder) {

        this.userRepository = userRepository;
        this.customerRepository = customerRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * Registers a new CUSTOMER: creates the Customer record and the login
     * (AppUser) linked to it, in one database transaction. If either save
     * fails, both are rolled back.
     */
    @Transactional
    public AuthResponse signup(SignupRequest request) {

        String fullName = request.fullName().trim();
        String email = normalizeEmail(request.email());
        String phone = request.phone().trim();

        if (userRepository.existsByEmailIgnoreCase(email)
                || customerRepository.existsByEmail(email)) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "An account with this email already exists"
            );
        }

        if (customerRepository.existsByPhone(phone)) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "An account with this phone number already exists"
            );
        }

        Customer customer = new Customer();
        customer.setName(fullName);
        customer.setEmail(email);
        customer.setPhone(phone);
        customer = customerRepository.save(customer);

        AppUser user = new AppUser();
        user.setFullName(fullName);
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setRole(UserRole.CUSTOMER);
        user.setCustomer(customer);
        user = userRepository.save(user);

        // Log only the IDs: never the password, and not the full email.
        log.info("operation=SIGNUP result=SUCCESS userId={} customerId={}",
            user.getId(), customer.getCustomerId());

        return toResponse(user, "Signup successful");
    }

    /**
     * Builds the response for the logged-in user (used by /login and /me).
     */
    public AuthResponse currentUser(AppUser user) {
        if (user == null) {
            throw new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Authentication required"
            );
        }
        return toResponse(user, "Authenticated");
    }

    private AuthResponse toResponse(AppUser user, String message) {
        return new AuthResponse(
            user.getId(),
            user.getFullName(),
            user.getEmail(),
            user.getRole().name(),
            message
        );
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase();
    }
}
