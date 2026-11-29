package com.salonbooking.api.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/** The email of an existing customer account to link to a stylist. */
public record StylistAccountRequest(@NotBlank @Email String email) {
}
