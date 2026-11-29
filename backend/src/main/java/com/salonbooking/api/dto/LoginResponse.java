package com.salonbooking.api.dto;

import com.salonbooking.domain.Customer;

public record LoginResponse(Long id, String name, String email, String role, String token) {
    public static LoginResponse from(Customer customer, String token) {
        return new LoginResponse(customer.getId(), customer.getName(), customer.getEmail(),
                customer.getRole().name(), token);
    }
}
