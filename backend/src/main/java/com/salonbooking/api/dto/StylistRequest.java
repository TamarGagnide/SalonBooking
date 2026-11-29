package com.salonbooking.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record StylistRequest(
        @NotBlank @Size(max = 255) String name,
        @Size(max = 255) String nameKa
) {
}
