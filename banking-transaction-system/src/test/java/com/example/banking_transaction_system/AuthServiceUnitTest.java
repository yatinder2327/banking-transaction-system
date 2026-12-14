package com.example.banking_transaction_system;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import com.example.banking_transaction_system.dto.AuthResponse;
import com.example.banking_transaction_system.dto.SignupRequest;
import com.example.banking_transaction_system.entity.AppUser;
import com.example.banking_transaction_system.entity.Customer;
import com.example.banking_transaction_system.enums.UserRole;
import com.example.banking_transaction_system.repository.AppUserRepository;
import com.example.banking_transaction_system.repository.CustomerRepository;
import com.example.banking_transaction_system.service.AuthService;

/**
 * Unit tests for AuthService (signup and current user) using Mockito mocks (no database needed).
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceUnitTest {

    private static final String PASSWORD = "Secret123";

    @Mock private AppUserRepository userRepository;
    @Mock private CustomerRepository customerRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @InjectMocks private AuthService authService;

    // Deliberately untidy input: the service should trim it and lower-case the email
    private SignupRequest signupRequest(String confirmPassword) {
        return new SignupRequest(
            " Asha Rao ", " Asha@Example.COM ", " 9876543210 ", PASSWORD, confirmPassword);
    }

    private void assertSignupFails(HttpStatus status, String reason, SignupRequest request) {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> authService.signup(request));
        assertEquals(status, ex.getStatusCode());
        assertEquals(reason, ex.getReason());
        verify(customerRepository, never()).save(any());
        verify(userRepository, never()).save(any());
    }

    // Signup creates a customer plus a linked CUSTOMER login with a hashed password
    @Test
    void signup_validRequest_createsCustomerAndLinkedUser() {
        when(passwordEncoder.encode(PASSWORD)).thenReturn("hashed");
        when(customerRepository.save(any(Customer.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

        AuthResponse res = authService.signup(signupRequest(PASSWORD));

        ArgumentCaptor<Customer> customer = ArgumentCaptor.forClass(Customer.class);
        ArgumentCaptor<AppUser> user = ArgumentCaptor.forClass(AppUser.class);
        verify(customerRepository).save(customer.capture());
        verify(userRepository).save(user.capture());

        assertEquals("Asha Rao", customer.getValue().getName());
        assertEquals("asha@example.com", customer.getValue().getEmail());
        assertEquals("9876543210", customer.getValue().getPhone());

        assertEquals("asha@example.com", user.getValue().getEmail());
        assertEquals("hashed", user.getValue().getPassword());
        assertEquals(UserRole.CUSTOMER, user.getValue().getRole());
        assertSame(customer.getValue(), user.getValue().getCustomer());

        assertEquals("CUSTOMER", res.role());
        assertEquals("Registration successful", res.message());
    }

    @Test
    void signup_passwordMismatch_throwsBadRequest() {
        assertSignupFails(HttpStatus.BAD_REQUEST,
            "Password and Confirm Password do not match", signupRequest("Different1"));
    }

    // Email already has a login
    @Test
    void signup_emailUsedByUser_throwsConflict() {
        when(userRepository.existsByEmailIgnoreCase("asha@example.com")).thenReturn(true);

        assertSignupFails(HttpStatus.CONFLICT, "Email is already registered", signupRequest(PASSWORD));
    }

    // Email belongs to a customer created by an admin (no login yet)
    @Test
    void signup_emailUsedByCustomer_throwsConflict() {
        when(customerRepository.existsByEmail("asha@example.com")).thenReturn(true);

        assertSignupFails(HttpStatus.CONFLICT, "Email is already registered", signupRequest(PASSWORD));
    }

    @Test
    void signup_phoneUsed_throwsConflict() {
        when(customerRepository.existsByPhone("9876543210")).thenReturn(true);

        assertSignupFails(HttpStatus.CONFLICT, "Phone number is already registered", signupRequest(PASSWORD));
    }

    @Test
    void currentUser_returnsUserDetails() {
        AppUser user = new AppUser();
        user.setFullName("Bank Admin");
        user.setEmail("admin@example.com");
        user.setRole(UserRole.ADMIN);

        AuthResponse res = authService.currentUser(user);

        assertEquals("Bank Admin", res.fullName());
        assertEquals("admin@example.com", res.email());
        assertEquals("ADMIN", res.role());
    }
}
