package com.salonbooking.api.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record ServiceRequest(
        @NotBlank @Size(max = 255) String name,
        @Size(max = 255) String nameKa,
        @Min(5) @Max(480) int durationMinutes,
        @NotNull @DecimalMin("0.00") BigDecimal price
) {
}
