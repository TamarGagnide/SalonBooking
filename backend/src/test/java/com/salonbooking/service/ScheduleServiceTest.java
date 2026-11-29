package com.salonbooking.service;

import com.salonbooking.domain.Appointment;
import com.salonbooking.domain.AppointmentStatus;
import com.salonbooking.domain.Stylist;
import com.salonbooking.repository.AppointmentRepository;
import com.salonbooking.repository.StylistRepository;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ScheduleServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 7);
    private static final Long STYLIST_ID = 5L;
    private static final Long STYLIST_ACCOUNT = 100L;

    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private StylistRepository stylistRepository;

    private ScheduleService scheduleService;
    private Stylist stylist;

    @BeforeEach
    void setUp() {
        scheduleService = new ScheduleService(appointmentRepository, stylistRepository);
        stylist = new Stylist("Nino");
        stylist.linkAccount(STYLIST_ACCOUNT);
    }

    private void givenStylistExists() {
        when(stylistRepository.findById(STYLIST_ID)).thenReturn(Optional.of(stylist));
    }

    @Test
    void stylist_canViewTheirOwnDay_queriedAsMidnightToMidnight() {
        givenStylistExists();
        when(appointmentRepository.findScheduleForStylist(any(), any(), any(), any())).thenReturn(List.of());

        List<Appointment> result = scheduleService.scheduleFor(STYLIST_ID, DAY, STYLIST_ACCOUNT, false);

        assertThat(result).isEmpty();
        verify(appointmentRepository).findScheduleForStylist(
                STYLIST_ID, DAY.atStartOfDay(), DAY.plusDays(1).atStartOfDay(), AppointmentStatus.ACTIVE);
    }

    @Test
    void admin_canViewAnyStylistsDay() {
        givenStylistExists();
        when(appointmentRepository.findScheduleForStylist(any(), any(), any(), any())).thenReturn(List.of());

        assertThat(scheduleService.scheduleFor(STYLIST_ID, DAY, 999L, true)).isEmpty();
    }

    @Test
    void anotherStylist_cannotViewSomeoneElsesDay() {
        givenStylistExists();

        assertThatThrownBy(() -> scheduleService.scheduleFor(STYLIST_ID, DAY, 200L, false))
                .isInstanceOf(UnauthorizedActionException.class);
        verifyNoInteractions(appointmentRepository);
    }

    @Test
    void stylistWithoutLinkedAccount_isNotViewableByAnyNonAdmin() {
        Stylist unlinked = new Stylist("Unlinked");
        when(stylistRepository.findById(STYLIST_ID)).thenReturn(Optional.of(unlinked));

        // A null account must never match a caller, even a caller id that happens to be null-like
        assertThatThrownBy(() -> scheduleService.scheduleFor(STYLIST_ID, DAY, 0L, false))
                .isInstanceOf(UnauthorizedActionException.class);
    }

    @Test
    void unknownStylist_isNotFound() {
        when(stylistRepository.findById(STYLIST_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> scheduleService.scheduleFor(STYLIST_ID, DAY, 1L, true))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void stylistForAccount_withoutLink_isNotFound() {
        when(stylistRepository.findByAccountId(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> scheduleService.stylistForAccount(1L))
                .isInstanceOf(EntityNotFoundException.class);
    }
}
