package com.salonbooking.api.dto;

import com.salonbooking.domain.WorkingHours;
import jakarta.validation.constraints.NotNull;

import java.time.DayOfWeek;
import java.time.LocalTime;

/** One working interval of a stylist on one weekday. Used for both requests and responses. */
public record WorkingHoursEntry(
        @NotNull DayOfWeek dayOfWeek,
        @NotNull LocalTime startTime,
        @NotNull LocalTime endTime
) {
    public static WorkingHoursEntry from(WorkingHours hours) {
        return new WorkingHoursEntry(hours.getDayOfWeek(), hours.getStartTime(), hours.getEndTime());
    }
}
