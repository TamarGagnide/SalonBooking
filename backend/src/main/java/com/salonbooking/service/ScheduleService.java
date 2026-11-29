package com.salonbooking.service;

import com.salonbooking.domain.Appointment;
import com.salonbooking.domain.AppointmentStatus;
import com.salonbooking.domain.Stylist;
import com.salonbooking.repository.AppointmentRepository;
import com.salonbooking.repository.StylistRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/** SALON-09: a stylist sees their own day, an admin sees anyone's, nobody else sees any. */
@Service
public class ScheduleService {

    private final AppointmentRepository appointmentRepository;
    private final StylistRepository stylistRepository;

    public ScheduleService(AppointmentRepository appointmentRepository, StylistRepository stylistRepository) {
        this.appointmentRepository = appointmentRepository;
        this.stylistRepository = stylistRepository;
    }

    @Transactional(readOnly = true)
    public List<Appointment> scheduleFor(Long stylistId, LocalDate date, Long callerId, boolean callerIsAdmin) {
        Stylist stylist = stylistRepository.findById(stylistId)
                .orElseThrow(() -> new EntityNotFoundException("Stylist " + stylistId + " not found"));
        boolean ownSchedule = stylist.getAccountId() != null && stylist.getAccountId().equals(callerId);
        if (!callerIsAdmin && !ownSchedule) {
            throw new UnauthorizedActionException("You can only view your own schedule");
        }
        return appointmentRepository.findScheduleForStylist(
                stylistId, date.atStartOfDay(), date.plusDays(1).atStartOfDay(), AppointmentStatus.ACTIVE);
    }

    /** The stylist profile linked to this login, if any. */
    @Transactional(readOnly = true)
    public Stylist stylistForAccount(Long accountId) {
        return stylistRepository.findByAccountId(accountId)
                .orElseThrow(() -> new EntityNotFoundException("No stylist is linked to this account"));
    }
}
