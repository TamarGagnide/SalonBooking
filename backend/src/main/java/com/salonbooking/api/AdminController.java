package com.salonbooking.api;

import com.salonbooking.api.dto.ServiceRequest;
import com.salonbooking.api.dto.ServiceResponse;
import com.salonbooking.api.dto.StylistAccountRequest;
import com.salonbooking.api.dto.StylistRequest;
import com.salonbooking.api.dto.StylistResponse;
import com.salonbooking.api.dto.WorkingHoursEntry;
import com.salonbooking.service.AdminCatalogService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Everything under /api/admin requires the ADMIN role (enforced in SecurityConfig). */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminCatalogService catalog;

    public AdminController(AdminCatalogService catalog) {
        this.catalog = catalog;
    }

    // ---- SALON-10 Manage Salon Services ----

    @PostMapping("/services")
    public ResponseEntity<ServiceResponse> createService(@Valid @RequestBody ServiceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ServiceResponse.from(catalog.createService(request)));
    }

    @PutMapping("/services/{id}")
    public ServiceResponse updateService(@PathVariable Long id, @Valid @RequestBody ServiceRequest request) {
        return ServiceResponse.from(catalog.updateService(id, request));
    }

    @DeleteMapping("/services/{id}")
    public ResponseEntity<Void> deleteService(@PathVariable Long id) {
        catalog.deleteService(id);
        return ResponseEntity.noContent().build();
    }

    // ---- Stylists ----

    @PostMapping("/stylists")
    public ResponseEntity<StylistResponse> createStylist(@Valid @RequestBody StylistRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(StylistResponse.from(catalog.createStylist(request)));
    }

    @PutMapping("/stylists/{id}")
    public StylistResponse updateStylist(@PathVariable Long id, @Valid @RequestBody StylistRequest request) {
        return StylistResponse.from(catalog.updateStylist(id, request));
    }

    @DeleteMapping("/stylists/{id}")
    public ResponseEntity<Void> deleteStylist(@PathVariable Long id) {
        catalog.deleteStylist(id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/stylists/{id}/account")
    public ResponseEntity<Void> linkStylistAccount(@PathVariable Long id, @Valid @RequestBody StylistAccountRequest request) {
        catalog.linkAccount(id, request.email());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/stylists/{id}/account")
    public ResponseEntity<Void> unlinkStylistAccount(@PathVariable Long id) {
        catalog.unlinkAccount(id);
        return ResponseEntity.noContent().build();
    }

    // ---- SALON-11 Manage Stylist Working Hours ----

    @GetMapping("/stylists/{id}/working-hours")
    public List<WorkingHoursEntry> getWorkingHours(@PathVariable Long id) {
        return catalog.getWorkingHours(id);
    }

    @PutMapping("/stylists/{id}/working-hours")
    public List<WorkingHoursEntry> replaceWorkingHours(@PathVariable Long id,
                                                         @RequestBody List<WorkingHoursEntry> entries) {
        return catalog.replaceWorkingHours(id, entries);
    }
}
