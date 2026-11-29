package com.salonbooking.api;

import com.salonbooking.api.dto.LoginResponse;
import com.salonbooking.domain.Customer;
import com.salonbooking.repository.CustomerRepository;
import com.salonbooking.security.TokenService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final CustomerRepository customerRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;

    public AuthController(CustomerRepository customerRepository,
                          PasswordEncoder passwordEncoder,
                          TokenService tokenService) {
        this.customerRepository = customerRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
    }

    // POST /api/auth/login - SALON-02 Customer Login. Returns the customer and a signed JWT.
    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        Customer customer = customerRepository.findByEmail(request.email())
                .filter(c -> passwordEncoder.matches(request.password(), c.getPasswordHash()))
                .orElseThrow(InvalidCredentialsException::new);
        return ResponseEntity.ok(LoginResponse.from(customer, tokenService.issue(customer)));
    }
}
