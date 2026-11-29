package com.salonbooking.security;

import com.salonbooking.domain.Customer;
import com.salonbooking.domain.Role;
import com.salonbooking.repository.CustomerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Creates the first administrator from ADMIN_EMAIL / ADMIN_PASSWORD at startup, so no admin
 * password ever lives in the repository.
 *
 * Safety rule: an existing NON-admin account with that email is never promoted. Otherwise anyone
 * who registered the admin email before the variables were set would become an administrator.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);
    static final int MIN_PASSWORD_LENGTH = 12;

    private final CustomerRepository customerRepository;
    private final PasswordEncoder passwordEncoder;
    private final String email;
    private final String password;

    public AdminBootstrap(CustomerRepository customerRepository,
                          PasswordEncoder passwordEncoder,
                          @Value("${app.admin.email:}") String email,
                          @Value("${app.admin.password:}") String password) {
        this.customerRepository = customerRepository;
        this.passwordEncoder = passwordEncoder;
        this.email = email;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() || password.isBlank()) {
            return; // not configured: no admin is created
        }
        if (password.length() < MIN_PASSWORD_LENGTH) {
            log.error("ADMIN_PASSWORD must be at least {} characters. No admin account was created.",
                    MIN_PASSWORD_LENGTH);
            return;
        }
        Optional<Customer> existing = customerRepository.findByEmail(email);
        if (existing.isEmpty()) {
            customerRepository.save(new Customer("Administrator", email, passwordEncoder.encode(password), Role.ADMIN));
            log.info("Created administrator account for {}", email);
        } else if (existing.get().getRole() == Role.ADMIN) {
            // The environment variable is the source of truth, so rotating it rotates the password
            existing.get().setPasswordHash(passwordEncoder.encode(password));
            customerRepository.save(existing.get());
            log.info("Updated administrator password for {}", email);
        } else {
            log.error("{} is already registered as a non-admin account. It was NOT promoted. "
                    + "Use a different ADMIN_EMAIL.", email);
        }
    }
}
