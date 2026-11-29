package com.salonbooking.service;

import com.salonbooking.api.dto.WorkingHoursEntry;

import java.util.List;

/** Rules for a stylist's weekly schedule: each interval is valid and none overlap on the same day. */
public final class WorkingHoursValidator {

    private WorkingHoursValidator() {
    }

    /** @throws IllegalArgumentException (mapped to HTTP 400) when the schedule is invalid */
    public static void validate(List<WorkingHoursEntry> entries) {
        for (WorkingHoursEntry entry : entries) {
            if (entry == null || entry.dayOfWeek() == null || entry.startTime() == null || entry.endTime() == null) {
                throw new IllegalArgumentException("Every working-hours entry needs dayOfWeek, startTime and endTime");
            }
            if (!entry.endTime().isAfter(entry.startTime())) {
                throw new IllegalArgumentException(
                        "Working hours on " + entry.dayOfWeek() + " must end after they start");
            }
        }
        for (int i = 0; i < entries.size(); i++) {
            for (int j = i + 1; j < entries.size(); j++) {
                WorkingHoursEntry a = entries.get(i);
                WorkingHoursEntry b = entries.get(j);
                boolean sameDay = a.dayOfWeek() == b.dayOfWeek();
                boolean overlap = a.startTime().isBefore(b.endTime()) && b.startTime().isBefore(a.endTime());
                if (sameDay && overlap) {
                    throw new IllegalArgumentException(
                            "Working hours on " + a.dayOfWeek() + " overlap each other");
                }
            }
        }
    }
}
