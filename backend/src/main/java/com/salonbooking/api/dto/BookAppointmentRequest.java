package com.salonbooking.api.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

/** The customer is not part of the request: it is taken from the authenticated token. */
public record BookAppointmentRequest(
        @NotNull Long stylistId,
        @NotNull Long serviceId,
        @NotNull LocalDateTime startTime,
        @NotNull LocalDateTime endTime
) {
}
