package com.salonbooking.security;

import com.salonbooking.domain.Customer;
import com.salonbooking.domain.Role;
import com.salonbooking.repository.CustomerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminBootstrapTest {

    private static final String EMAIL = "boss@salon.example";
    private static final String STRONG_PASSWORD = "a-long-enough-password";

    @Mock
    private CustomerRepository customerRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        lenient().when(passwordEncoder.encode(any())).thenAnswer(inv -> "hashed:" + inv.getArgument(0));
    }

    private AdminBootstrap bootstrap(String email, String password) {
        return new AdminBootstrap(customerRepository, passwordEncoder, email, password);
    }

    @Test
    void whenNotConfigured_nothingHappens() {
        bootstrap("", "").run(null);
        bootstrap(EMAIL, "").run(null);

        verifyNoInteractions(customerRepository);
    }

    @Test
    void whenPasswordIsTooShort_noAccountIsCreated() {
        bootstrap(EMAIL, "short").run(null);

        verify(customerRepository, never()).save(any());
    }

    @Test
    void whenEmailIsFree_createsAnAdminWithAHashedPassword() {
        when(customerRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        bootstrap(EMAIL, STRONG_PASSWORD).run(null);

        ArgumentCaptor<Customer> saved = ArgumentCaptor.forClass(Customer.class);
        verify(customerRepository).save(saved.capture());
        assertThat(saved.getValue().getRole()).isEqualTo(Role.ADMIN);
        assertThat(saved.getValue().getEmail()).isEqualTo(EMAIL);
        assertThat(saved.getValue().getPasswordHash()).isEqualTo("hashed:" + STRONG_PASSWORD);
    }

    @Test
    void whenEmailBelongsToARegularCustomer_itIsNotPromoted() {
        // Otherwise anyone who registered the admin's email first would become an admin
        Customer squatter = new Customer("Squatter", EMAIL, "hash");
        when(customerRepository.findByEmail(EMAIL)).thenReturn(Optional.of(squatter));

        bootstrap(EMAIL, STRONG_PASSWORD).run(null);

        assertThat(squatter.getRole()).isEqualTo(Role.CUSTOMER);
        verify(customerRepository, never()).save(any());
    }

    @Test
    void whenAdminAlreadyExists_thePasswordIsRotatedFromTheEnvironment() {
        Customer admin = new Customer("Administrator", EMAIL, "old-hash", Role.ADMIN);
        when(customerRepository.findByEmail(EMAIL)).thenReturn(Optional.of(admin));

        bootstrap(EMAIL, STRONG_PASSWORD).run(null);

        assertThat(admin.getPasswordHash()).isEqualTo("hashed:" + STRONG_PASSWORD);
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
    }
}
