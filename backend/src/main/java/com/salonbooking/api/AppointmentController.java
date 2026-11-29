package com.salonbooking.api;

import com.salonbooking.api.dto.*;
import com.salonbooking.domain.Appointment;
import com.salonbooking.domain.Customer;
import com.salonbooking.domain.SalonService;
import com.salonbooking.domain.Stylist;
import com.salonbooking.repository.CustomerRepository;
import com.salonbooking.repository.SalonServiceRepository;
import com.salonbooking.repository.StylistRepository;
import com.salonbooking.service.AppointmentNotFoundException;
import com.salonbooking.service.AppointmentService;
import com.salonbooking.security.TokenService;
import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
public class AppointmentController {

    private final AppointmentService appointmentService;
    private final CustomerRepository customerRepository;
    private final StylistRepository stylistRepository;
    private final SalonServiceRepository salonServiceRepository;
    private final com.salonbooking.repository.AppointmentRepository appointmentRepository;

    public AppointmentController(AppointmentService appointmentService,
                                  CustomerRepository customerRepository,
                                  StylistRepository stylistRepository,
                                  SalonServiceRepository salonServiceRepository,
                                  com.salonbooking.repository.AppointmentRepository appointmentRepository) {
        this.appointmentService = appointmentService;
        this.customerRepository = customerRepository;
        this.stylistRepository = stylistRepository;
        this.salonServiceRepository = salonServiceRepository;
        this.appointmentRepository = appointmentRepository;
    }

    // GET /api/stylists/{id}/availability - SALON-05 Check Appointment Availability
    @GetMapping("/api/stylists/{stylistId}/availability")
    public AvailabilityResponse checkAvailability(@PathVariable Long stylistId,
                                                    @RequestParam LocalDateTime startTime,
                                                    @RequestParam LocalDateTime endTime) {
        boolean available = appointmentService.isAvailable(stylistId, startTime, endTime);
        return new AvailabilityResponse(stylistId, startTime.toString(), endTime.toString(), available);
    }

    // POST /api/appointments - SALON-06 Book an Appointment
    @PostMapping("/api/appointments")
    public ResponseEntity<AppointmentResponse> bookAppointment(
            @Valid @RequestBody BookAppointmentRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal Jwt jwt) {
        String key = (idempotencyKey == null || idempotencyKey.isBlank()) ? null : idempotencyKey.trim();
        if (key != null && key.length() > 64) {
            throw new IllegalArgumentException("Idempotency-Key must be at most 64 characters");
        }
        // Identity comes from the verified token, never from the request body.
        Customer customer = findOrThrow(customerRepository, TokenService.customerId(jwt));
        Stylist stylist = findOrThrow(stylistRepository, request.stylistId());
        SalonService service = findOrThrow(salonServiceRepository, request.serviceId());

        Appointment appointment = appointmentService.bookAppointment(
                customer, stylist, service, request.startTime(), request.endTime(), key);

        return ResponseEntity.status(HttpStatus.CREATED).body(AppointmentResponse.from(appointment));
    }

    // GET /api/appointments/mine - SALON-07 View My Appointments (newest first, only the caller's own)
    @GetMapping("/api/appointments/mine")
    public List<AppointmentResponse> myAppointments(@AuthenticationPrincipal Jwt jwt) {
        return appointmentRepository.findByCustomerIdOrderByStartTimeDesc(TokenService.customerId(jwt))
                .stream().map(AppointmentResponse::from).toList();
    }

    // DELETE /api/appointments/{id} - SALON-08 Cancel an Appointment
    @DeleteMapping("/api/appointments/{appointmentId}")
    public ResponseEntity<AppointmentResponse> cancelAppointment(@PathVariable Long appointmentId,
                                                                   @AuthenticationPrincipal Jwt jwt) {
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new AppointmentNotFoundException(appointmentId));

        appointmentService.cancelAppointment(appointment, TokenService.customerId(jwt));

        return ResponseEntity.ok(AppointmentResponse.from(appointment));
    }

    private static <T, ID> T findOrThrow(org.springframework.data.jpa.repository.JpaRepository<T, ID> repository, ID id) {
        return repository.findById(id).orElseThrow(() -> new EntityNotFoundException(id + " not found"));
    }
}
