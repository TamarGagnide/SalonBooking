package com.salonbooking.service;

import com.salonbooking.api.dto.ServiceRequest;
import com.salonbooking.api.dto.StylistRequest;
import com.salonbooking.api.dto.WorkingHoursEntry;
import com.salonbooking.domain.SalonService;
import com.salonbooking.domain.Stylist;
import com.salonbooking.domain.WorkingHours;
import com.salonbooking.domain.Customer;
import com.salonbooking.domain.Role;
import com.salonbooking.repository.CustomerRepository;
import com.salonbooking.repository.SalonServiceRepository;
import com.salonbooking.repository.StylistRepository;
import com.salonbooking.repository.WorkingHoursRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** SALON-10 (services) and SALON-11 (stylists and their working hours). Admin only, see SecurityConfig. */
@Service
public class AdminCatalogService {

    private final SalonServiceRepository serviceRepository;
    private final StylistRepository stylistRepository;
    private final WorkingHoursRepository workingHoursRepository;
    private final CustomerRepository customerRepository;

    public AdminCatalogService(SalonServiceRepository serviceRepository,
                               StylistRepository stylistRepository,
                               WorkingHoursRepository workingHoursRepository,
                               CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
        this.serviceRepository = serviceRepository;
        this.stylistRepository = stylistRepository;
        this.workingHoursRepository = workingHoursRepository;
    }

    public SalonService createService(ServiceRequest request) {
        return serviceRepository.save(new SalonService(
                request.name().trim(), blankToNull(request.nameKa()), request.durationMinutes(), request.price()));
    }

    @Transactional
    public SalonService updateService(Long id, ServiceRequest request) {
        SalonService service = serviceRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Service " + id + " not found"));
        service.update(request.name().trim(), blankToNull(request.nameKa()),
                request.durationMinutes(), request.price());
        return service;
    }

    /** Fails with a data-integrity error (HTTP 409) when appointments still reference the service. */
    public void deleteService(Long id) {
        if (!serviceRepository.existsById(id)) {
            throw new EntityNotFoundException("Service " + id + " not found");
        }
        serviceRepository.deleteById(id);
        serviceRepository.flush();
    }

    public Stylist createStylist(StylistRequest request) {
        return stylistRepository.save(new Stylist(request.name().trim(), blankToNull(request.nameKa())));
    }

    @Transactional
    public Stylist updateStylist(Long id, StylistRequest request) {
        Stylist stylist = requireStylist(id);
        stylist.update(request.name().trim(), blankToNull(request.nameKa()));
        return stylist;
    }

    /** Removes the stylist and their working hours. Fails with HTTP 409 when appointments reference them. */
    @Transactional
    public void deleteStylist(Long id) {
        Stylist stylist = requireStylist(id);
        demoteLinkedAccount(stylist);
        workingHoursRepository.deleteByStylistId(id);
        stylistRepository.deleteById(id);
        stylistRepository.flush();
    }

    @Transactional(readOnly = true)
    public List<WorkingHoursEntry> getWorkingHours(Long stylistId) {
        requireStylist(stylistId);
        return workingHoursRepository.findByStylistIdOrderByDayOfWeekAscStartTimeAsc(stylistId)
                .stream().map(WorkingHoursEntry::from).toList();
    }

    /**
     * Replaces the stylist's whole weekly schedule. Existing appointments are not touched: they stay
     * booked even if they now fall outside the new hours, and only new bookings use the new hours.
     */
    @Transactional
    public List<WorkingHoursEntry> replaceWorkingHours(Long stylistId, List<WorkingHoursEntry> entries) {
        Stylist stylist = requireStylist(stylistId);
        WorkingHoursValidator.validate(entries);
        workingHoursRepository.deleteByStylistId(stylistId);
        workingHoursRepository.flush();
        workingHoursRepository.saveAll(entries.stream()
                .map(e -> new WorkingHours(stylist, e.dayOfWeek(), e.startTime(), e.endTime()))
                .toList());
        return getWorkingHours(stylistId);
    }

    /**
     * Lets an existing customer log in as this stylist: links the account and gives it the STYLIST role.
     * An admin keeps the ADMIN role. The new role is in the token from the next login.
     * Linking an account that already belongs to another stylist fails with HTTP 409.
     */
    @Transactional
    public void linkAccount(Long stylistId, String email) {
        Stylist stylist = requireStylist(stylistId);
        Customer account = customerRepository.findByEmail(email)
                .orElseThrow(() -> new EntityNotFoundException("No account with email " + email));
        if (stylist.getAccountId() != null && !stylist.getAccountId().equals(account.getId())) {
            demoteLinkedAccount(stylist); // the previous login no longer belongs to this stylist
        }
        stylist.linkAccount(account.getId());
        if (account.getRole() == Role.CUSTOMER) {
            account.setRole(Role.STYLIST);
        }
        stylistRepository.saveAndFlush(stylist);
    }

    /** Removes the stylist login. A STYLIST account goes back to CUSTOMER. */
    @Transactional
    public void unlinkAccount(Long stylistId) {
        Stylist stylist = requireStylist(stylistId);
        demoteLinkedAccount(stylist);
        stylist.linkAccount(null);
    }

    private void demoteLinkedAccount(Stylist stylist) {
        Long accountId = stylist.getAccountId();
        if (accountId != null) {
            customerRepository.findById(accountId).ifPresent(account -> {
                if (account.getRole() == Role.STYLIST) {
                    account.setRole(Role.CUSTOMER);
                }
            });
        }
    }

    private Stylist requireStylist(Long id) {
        return stylistRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Stylist " + id + " not found"));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
