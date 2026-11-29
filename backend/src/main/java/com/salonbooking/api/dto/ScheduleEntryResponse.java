package com.salonbooking.api.dto;

import com.salonbooking.domain.Appointment;

import java.time.LocalDateTime;

/** One line of a stylist's day. Shows the customer's name but never their email or account id. */
public record ScheduleEntryResponse(
        Long id,
        LocalDateTime startTime,
        LocalDateTime endTime,
        String customerName,
        Long serviceId,
        String serviceName,
        String serviceNameKa
) {
    public static ScheduleEntryResponse from(Appointment appointment) {
        return new ScheduleEntryResponse(
                appointment.getId(),
                appointment.getStartTime(),
                appointment.getEndTime(),
                appointment.getCustomer().getName(),
                appointment.getService().getId(),
                appointment.getService().getName(),
                appointment.getService().getNameKa());
    }
}
