package com.salonbooking.service;

import com.salonbooking.domain.*;
import com.salonbooking.repository.AppointmentRepository;
import com.salonbooking.repository.WorkingHoursRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
public class AppointmentService {

    private final AppointmentRepository appointmentRepository;
    private final WorkingHoursRepository workingHoursRepository;

    public AppointmentService(AppointmentRepository appointmentRepository,
                               WorkingHoursRepository workingHoursRepository) {
        this.appointmentRepository = appointmentRepository;
        this.workingHoursRepository = workingHoursRepository;
    }

    public boolean isAvailable(Long stylistId, LocalDateTime start, LocalDateTime end) {
        if (!end.isAfter(start)) {
            return false;
        }
        if (!isWithinWorkingHours(stylistId, start, end)) {
            return false;
        }
        List<Appointment> overlapping = appointmentRepository.findOverlapping(
                stylistId, start, end, AppointmentStatus.ACTIVE);
        return overlapping.isEmpty();
    }

    public Appointment bookAppointment(Customer customer, Stylist stylist, SalonService service,
                                        LocalDateTime start, LocalDateTime end) {
        return bookAppointment(customer, stylist, service, start, end, null);
    }

    /**
     * Books a slot. With an idempotency key, repeating the same request returns the original
     * appointment; the same key with a different request is rejected.
     *
     * Deliberately not @Transactional: the insert runs in the repository's own transaction, so a
     * constraint violation has already rolled back and the key can safely be looked up again.
     */
    public Appointment bookAppointment(Customer customer, Stylist stylist, SalonService service,
                                        LocalDateTime start, LocalDateTime end, String idempotencyKey) {
        if (idempotencyKey != null) {
            Optional<Appointment> replay = findReplay(customer, stylist, service, start, end, idempotencyKey);
            if (replay.isPresent()) {
                return replay.get();
            }
        }
        if (!isAvailable(stylist.getId(), start, end)) {
            throw new SlotUnavailableException(
                    "Stylist " + stylist.getId() + " is not available from " + start + " to " + end);
        }
        Appointment appointment = new Appointment(customer, stylist, service, start, end, idempotencyKey);
        try {
            return appointmentRepository.save(appointment);
        } catch (DataIntegrityViolationException raceConditionDetectedByDatabase) {
            // Two identical requests raced: the loser finds the winner's row and returns it.
            if (idempotencyKey != null) {
                Optional<Appointment> winner = findReplay(customer, stylist, service, start, end, idempotencyKey);
                if (winner.isPresent()) {
                    return winner.get();
                }
            }
            throw new SlotUnavailableException(
                    "Stylist " + stylist.getId() + " was booked concurrently for this slot");
        }
    }

    private Optional<Appointment> findReplay(Customer customer, Stylist stylist, SalonService service,
                                             LocalDateTime start, LocalDateTime end, String key) {
        return appointmentRepository.findByCustomerIdAndIdempotencyKey(customer.getId(), key)
                .map(existing -> {
                    boolean same = existing.getStylist().getId().equals(stylist.getId())
                            && existing.getService().getId().equals(service.getId())
                            && existing.getStartTime().equals(start)
                            && existing.getEndTime().equals(end);
                    if (!same) {
                        throw new IdempotencyKeyReuseException(
                                "Idempotency-Key was already used for a different booking request");
                    }
                    return existing;
                });
    }

    @Transactional
    public void cancelAppointment(Appointment appointment, Long requestingCustomerId) {
        if (!appointment.getCustomer().getId().equals(requestingCustomerId)) {
            throw new UnauthorizedActionException(
                    "Customer " + requestingCustomerId + " cannot cancel another customer's appointment");
        }
        appointment.cancel();
        appointmentRepository.save(appointment);
    }

    private boolean isWithinWorkingHours(Long stylistId, LocalDateTime start, LocalDateTime end) {
        if (!start.toLocalDate().equals(end.toLocalDate())) {
            return false;
        }
        List<WorkingHours> dayHours = workingHoursRepository.findByStylistIdAndDayOfWeek(
                stylistId, start.getDayOfWeek());
        return dayHours.stream().anyMatch(wh ->
                !start.toLocalTime().isBefore(wh.getStartTime())
                        && !end.toLocalTime().isAfter(wh.getEndTime()));
    }
}
