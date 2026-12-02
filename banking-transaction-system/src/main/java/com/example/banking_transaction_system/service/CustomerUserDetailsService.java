package com.example.banking_transaction_system.service;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import com.example.banking_transaction_system.repository.AppUserRepository;

/**
 * Spring Security calls this during login to load the user by email.
 * AppUser already implements UserDetails, so it is returned directly.
 */
@Service
public class CustomerUserDetailsService implements UserDetailsService {

    private final AppUserRepository userRepository;

    public CustomerUserDetailsService(AppUserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        return userRepository.findByEmail(email.trim().toLowerCase())
            .orElseThrow(() -> new UsernameNotFoundException("Invalid email or password"));
    }
}
