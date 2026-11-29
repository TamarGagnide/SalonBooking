package com.salonbooking.api;

import com.salonbooking.api.dto.ScheduleEntryResponse;
import com.salonbooking.api.dto.StylistResponse;
import com.salonbooking.security.TokenService;
import com.salonbooking.service.ScheduleService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
public class ScheduleController {

    private final ScheduleService scheduleService;

    public ScheduleController(ScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    // GET /api/stylists/mine - the stylist profile linked to the logged-in account (404 if none)
    @GetMapping("/api/stylists/mine")
    public StylistResponse myStylistProfile(@AuthenticationPrincipal Jwt jwt) {
        return StylistResponse.from(scheduleService.stylistForAccount(TokenService.customerId(jwt)));
    }

    // GET /api/stylists/{id}/schedule?date=YYYY-MM-DD - SALON-09 View Stylist Schedule
    // Allowed for the stylist themself and for admins; everyone else gets 403.
    @GetMapping("/api/stylists/{stylistId}/schedule")
    public List<ScheduleEntryResponse> schedule(
            @PathVariable Long stylistId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @AuthenticationPrincipal Jwt jwt) {
        boolean admin = "ADMIN".equals(jwt.getClaimAsString("role"));
        LocalDate day = date != null ? date : LocalDate.now();
        return scheduleService.scheduleFor(stylistId, day, TokenService.customerId(jwt), admin)
                .stream().map(ScheduleEntryResponse::from).toList();
    }
}
