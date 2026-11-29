package com.salonbooking.service;

import com.salonbooking.api.dto.WorkingHoursEntry;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkingHoursValidatorTest {

    private static WorkingHoursEntry entry(DayOfWeek day, int fromHour, int toHour) {
        return new WorkingHoursEntry(day, LocalTime.of(fromHour, 0), LocalTime.of(toHour, 0));
    }

    @Test
    void emptySchedule_isValid_meaningTheStylistIsNeverAvailable() {
        assertThatCode(() -> WorkingHoursValidator.validate(List.of())).doesNotThrowAnyException();
    }

    @Test
    void splitShiftOnOneDay_isValid() {
        assertThatCode(() -> WorkingHoursValidator.validate(List.of(
                entry(DayOfWeek.MONDAY, 9, 12), entry(DayOfWeek.MONDAY, 13, 18)))).doesNotThrowAnyException();
    }

    @Test
    void touchingIntervals_areValid() {
        assertThatCode(() -> WorkingHoursValidator.validate(List.of(
                entry(DayOfWeek.MONDAY, 9, 12), entry(DayOfWeek.MONDAY, 12, 18)))).doesNotThrowAnyException();
    }

    @Test
    void sameHoursOnDifferentDays_areValid() {
        assertThatCode(() -> WorkingHoursValidator.validate(List.of(
                entry(DayOfWeek.MONDAY, 9, 18), entry(DayOfWeek.TUESDAY, 9, 18)))).doesNotThrowAnyException();
    }

    @Test
    void overlappingIntervalsOnTheSameDay_areRejected() {
        assertThatThrownBy(() -> WorkingHoursValidator.validate(List.of(
                entry(DayOfWeek.MONDAY, 9, 13), entry(DayOfWeek.MONDAY, 12, 18))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("overlap");
    }

    @Test
    void intervalEndingBeforeItStarts_isRejected() {
        assertThatThrownBy(() -> WorkingHoursValidator.validate(List.of(entry(DayOfWeek.MONDAY, 18, 9))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("end after");
    }

    @Test
    void zeroLengthInterval_isRejected() {
        assertThatThrownBy(() -> WorkingHoursValidator.validate(List.of(entry(DayOfWeek.MONDAY, 9, 9))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void entryWithMissingField_isRejectedInsteadOfCrashing() {
        assertThatThrownBy(() -> WorkingHoursValidator.validate(List.of(
                new WorkingHoursEntry(DayOfWeek.MONDAY, null, LocalTime.of(10, 0)))))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
