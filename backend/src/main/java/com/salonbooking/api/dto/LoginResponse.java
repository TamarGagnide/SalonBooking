package com.salonbooking.api.dto;

import com.salonbooking.domain.Customer;

public record LoginResponse(Long id, String name, String email, String token) {
    public static LoginResponse from(Customer customer, String token) {
        return new LoginResponse(customer.getId(), customer.getName(), customer.getEmail(), token);
    }
}
