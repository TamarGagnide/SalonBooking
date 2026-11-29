package com.salonbooking.api;

import com.salonbooking.domain.*;
import com.salonbooking.repository.*;
import com.salonbooking.security.TokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * NFR-04: access control, verified through the real HTTP layer and security filter chain against
 * real PostgreSQL (same setup as AppointmentRepositoryIntegrationTest).
 */
@SpringBootTest
@AutoConfigureMockMvc
class AccessControlIntegrationTest {

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        String dbHost = System.getProperty("integrationTest.dbHost", "localhost");
        String dbPort = System.getProperty("integrationTest.dbPort", "5432");
        registry.add("spring.datasource.url", () -> "jdbc:postgresql://" + dbHost + ":" + dbPort + "/salonbooking");
        registry.add("spring.datasource.username", () -> "salonbooking");
        registry.add("spring.datasource.password", () -> "salonbooking");
    }

    @Autowired private MockMvc mvc;
    @Autowired private TokenService tokenService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private CustomerRepository customerRepository;
    @Autowired private StylistRepository stylistRepository;
    @Autowired private SalonServiceRepository salonServiceRepository;
    @Autowired private WorkingHoursRepository workingHoursRepository;
    @Autowired private AppointmentRepository appointmentRepository;

    private Customer ana;
    private Customer beka;
    private Stylist stylist;
    private SalonService service;
    private LocalDateTime start;

    @BeforeEach
    void setUp() {
        long n = System.nanoTime();
        ana = customerRepository.save(new Customer("Ana", "ana-" + n + "@example.com", passwordEncoder.encode("secret1")));
        beka = customerRepository.save(new Customer("Beka", "beka-" + n + "@example.com", passwordEncoder.encode("secret2")));
        stylist = stylistRepository.save(new Stylist("Nino-" + n));
        service = salonServiceRepository.save(new SalonService("Haircut", 60, BigDecimal.valueOf(30)));
        // Open every day so the test never depends on which weekday it runs
        for (DayOfWeek day : DayOfWeek.values()) {
            workingHoursRepository.save(new WorkingHours(stylist, day, LocalTime.of(8, 0), LocalTime.of(20, 0)));
        }
        start = LocalDate.now().plusWeeks(1).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))
                .atTime(10, 0);
    }

    private String bearer(Customer customer) {
        return "Bearer " + tokenService.issue(customer);
    }

    private String bookingBody(Long customerIdInBody) {
        String customerField = customerIdInBody == null ? "" : "\"customerId\":" + customerIdInBody + ",";
        return "{" + customerField + "\"stylistId\":" + stylist.getId() + ",\"serviceId\":" + service.getId()
                + ",\"startTime\":\"" + start + "\",\"endTime\":\"" + start.plusHours(1) + "\"}";
    }

    private Appointment bookedFor(Customer customer) {
        return appointmentRepository.save(new Appointment(customer, stylist, service, start, start.plusHours(1)));
    }

    // ---- public endpoints ----

    @Test
    void publicEndpoints_workWithoutToken() throws Exception {
        mvc.perform(get("/api/stylists")).andExpect(status().isOk());
        mvc.perform(get("/api/services")).andExpect(status().isOk());
        mvc.perform(get("/api/stylists/" + stylist.getId() + "/availability")
                        .param("startTime", start.toString()).param("endTime", start.plusHours(1).toString()))
                .andExpect(status().isOk());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    // ---- login ----

    @Test
    void login_withCorrectPassword_returnsTokenThatWorksOnProtectedEndpoint() throws Exception {
        String response = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + ana.getEmail() + "\",\"password\":\"secret1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ana.getId()))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String token = response.replaceAll(".*\"token\":\"([^\"]+)\".*", "$1");

        mvc.perform(post("/api/appointments").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(bookingBody(null)))
                .andExpect(status().isCreated());
    }

    @Test
    void login_withWrongPassword_returns401AndNoToken() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + ana.getEmail() + "\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.token").doesNotExist());
    }

    // ---- authentication required ----

    @Test
    void booking_withoutToken_returns401() throws Exception {
        mvc.perform(post("/api/appointments").contentType(MediaType.APPLICATION_JSON).content(bookingBody(ana.getId())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void cancelling_withoutToken_returns401AndLeavesAppointmentActive() throws Exception {
        Appointment appointment = bookedFor(ana);

        mvc.perform(delete("/api/appointments/" + appointment.getId())).andExpect(status().isUnauthorized());

        assertThat(appointmentRepository.findById(appointment.getId()).orElseThrow().getStatus())
                .isEqualTo(AppointmentStatus.ACTIVE);
    }

    @Test
    void garbageToken_returns401() throws Exception {
        mvc.perform(post("/api/appointments").header("Authorization", "Bearer not.a.jwt")
                        .contentType(MediaType.APPLICATION_JSON).content(bookingBody(null)))
                .andExpect(status().isUnauthorized());
    }

    // ---- authorization: you can only act as yourself ----

    @Test
    void booking_ignoresCustomerIdInBody_andUsesTheTokenOwner() throws Exception {
        // Beka's token, but the body claims to be Ana
        mvc.perform(post("/api/appointments").header("Authorization", bearer(beka))
                        .contentType(MediaType.APPLICATION_JSON).content(bookingBody(ana.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerId").value(beka.getId()));
    }

    @Test
    void cancelling_anotherCustomersAppointment_returns403AndLeavesItActive() throws Exception {
        Appointment anas = bookedFor(ana);

        mvc.perform(delete("/api/appointments/" + anas.getId()).header("Authorization", bearer(beka)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error", containsString("cannot cancel")));

        assertThat(appointmentRepository.findById(anas.getId()).orElseThrow().getStatus())
                .isEqualTo(AppointmentStatus.ACTIVE);
    }

    @Test
    void cancelling_ownAppointment_succeeds() throws Exception {
        Appointment anas = bookedFor(ana);

        mvc.perform(delete("/api/appointments/" + anas.getId()).header("Authorization", bearer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    // ---- SALON-07: my appointments ----

    @Test
    void myAppointments_withoutToken_returns401() throws Exception {
        mvc.perform(get("/api/appointments/mine")).andExpect(status().isUnauthorized());
    }

    @Test
    void myAppointments_returnsOnlyTheCallersAppointments_newestFirst() throws Exception {
        Appointment earlier = bookedFor(ana);
        Appointment later = appointmentRepository.save(new Appointment(
                ana, stylist, service, start.plusHours(3), start.plusHours(4)));
        Appointment bekas = appointmentRepository.save(new Appointment(
                beka, stylist, service, start.plusHours(6), start.plusHours(7)));

        mvc.perform(get("/api/appointments/mine").header("Authorization", bearer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(later.getId()))
                .andExpect(jsonPath("$[1].id").value(earlier.getId()))
                .andExpect(jsonPath("$[?(@.id == " + bekas.getId() + ")]").isEmpty());
    }

    @Test
    void myAppointments_includesCancelledOnes_soHistoryIsVisible() throws Exception {
        Appointment appointment = bookedFor(ana);
        appointment.cancel();
        appointmentRepository.save(appointment);

        mvc.perform(get("/api/appointments/mine").header("Authorization", bearer(ana)))
                .andExpect(jsonPath("$[0].status").value("CANCELLED"));
    }

    @Test
    void cancelling_missingAppointment_returns404() throws Exception {
        mvc.perform(delete("/api/appointments/999999999").header("Authorization", bearer(ana)))
                .andExpect(status().isNotFound());
    }
}
