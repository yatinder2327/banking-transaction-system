
package com.example.banking_transaction_system.service;

import java.util.Locale;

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

/**
 * Business logic for user registration and current-user details.
 * Signup creates both a Customer profile and a linked login user (AppUser) in one DB transaction.
 */
@Service
public class AuthService {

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
     * Registers a new customer user. Email/phone must be unique.
     * If any step fails, the whole signup is rolled back (@Transactional).
     */
    @Transactional
    public AuthResponse signup(SignupRequest request) {

        // Normalise input (email stored in lower case)
        String name = request.fullName().trim();
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String phone = request.phone().trim();

        if (!request.password().equals(request.confirmPassword())) {

            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Password and Confirm Password do not match"
            );
        }

        if (userRepository.existsByEmailIgnoreCase(email)
                || customerRepository.existsByEmail(email)) {

            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Email is already registered"
            );
        }

        if (customerRepository.existsByPhone(phone)) {

            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Phone number is already registered"
            );
        }

        // Step 1: Create Customer
        Customer customer = new Customer();

        customer.setName(name);
        customer.setEmail(email);
        customer.setPhone(phone);

        Customer savedCustomer =
                customerRepository.save(customer);

        // Step 2: Create Login User
        AppUser user = new AppUser();

        user.setFullName(name);
        user.setEmail(email);

        // Never save plain-text passwords
        user.setPassword(
            passwordEncoder.encode(request.password())
        );

        user.setCustomer(savedCustomer);

        // Public signup can only create CUSTOMER
        user.setRole(UserRole.CUSTOMER);

        AppUser savedUser = userRepository.save(user);

        return new AuthResponse(
            savedUser.getId(),
            savedUser.getFullName(),
            savedUser.getEmail(),
            savedUser.getRole().name(),
            "Registration successful"
        );
    }

    // Builds the response for the currently logged-in user
    @Transactional(readOnly = true)
    public AuthResponse currentUser(AppUser user) {

        return new AuthResponse(
            user.getId(),
            user.getFullName(),
            user.getEmail(),
            user.getRole().name(),
            "Authenticated successfully"
        );
    }
}
