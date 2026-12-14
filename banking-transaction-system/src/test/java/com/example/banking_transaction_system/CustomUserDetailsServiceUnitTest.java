package com.example.banking_transaction_system;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import com.example.banking_transaction_system.entity.AppUser;
import com.example.banking_transaction_system.enums.UserRole;
import com.example.banking_transaction_system.repository.AppUserRepository;
import com.example.banking_transaction_system.service.CustomUserDetailsService;

/**
 * Unit tests for the user lookup Spring Security performs at login (no database needed).
 */
@ExtendWith(MockitoExtension.class)
class CustomUserDetailsServiceUnitTest {

    @Mock private AppUserRepository userRepository;
    @InjectMocks private CustomUserDetailsService userDetailsService;

    // Spaces around the email are ignored; the role is exposed as a ROLE_ authority
    @Test
    void loadUserByUsername_existing_returnsUserWithRole() {
        AppUser user = new AppUser();
        user.setEmail("admin@example.com");
        user.setPassword("hashed");
        user.setRole(UserRole.ADMIN);
        when(userRepository.findByEmailIgnoreCase("admin@example.com")).thenReturn(Optional.of(user));

        UserDetails res = userDetailsService.loadUserByUsername(" admin@example.com ");

        assertEquals("admin@example.com", res.getUsername());
        assertEquals("hashed", res.getPassword());
        assertEquals("ROLE_ADMIN", res.getAuthorities().iterator().next().getAuthority());
    }

    @Test
    void loadUserByUsername_missing_throwsUsernameNotFound() {
        when(userRepository.findByEmailIgnoreCase("nobody@example.com")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class,
            () -> userDetailsService.loadUserByUsername("nobody@example.com"));
    }
}
