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
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** SALON-09 and the account linking that makes a stylist able to log in. */
@SpringBootTest
@AutoConfigureMockMvc
class ScheduleIntegrationTest {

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
    @Autowired private AppointmentRepository appointmentRepository;

    private Customer admin;
    private Customer customer;     // an ordinary customer
    private Customer nino;         // will be linked to stylist ninoProfile
    private Customer lela;         // will be linked to stylist lelaProfile
    private Stylist ninoProfile;
    private Stylist lelaProfile;
    private SalonService service;
    private final LocalDate day = LocalDate.now().plusWeeks(3);

    @BeforeEach
    void setUp() {
        long n = System.nanoTime();
        String hash = passwordEncoder.encode("secret-secret");
        admin = customerRepository.save(new Customer("Boss", "boss-" + n + "@example.com", hash, Role.ADMIN));
        customer = customerRepository.save(new Customer("Ana", "ana-" + n + "@example.com", hash));
        nino = customerRepository.save(new Customer("Nino login", "nino-" + n + "@example.com", hash, Role.STYLIST));
        lela = customerRepository.save(new Customer("Lela login", "lela-" + n + "@example.com", hash, Role.STYLIST));
        ninoProfile = new Stylist("Nino-" + n);
        ninoProfile.linkAccount(nino.getId());
        ninoProfile = stylistRepository.save(ninoProfile);
        lelaProfile = new Stylist("Lela-" + n);
        lelaProfile.linkAccount(lela.getId());
        lelaProfile = stylistRepository.save(lelaProfile);
        service = salonServiceRepository.save(new SalonService("Cut-" + n, 60, BigDecimal.TEN));
    }

    private String bearer(Customer c) {
        return "Bearer " + tokenService.issue(c);
    }

    private Appointment book(Stylist stylist, LocalDateTime start) {
        return appointmentRepository.save(new Appointment(customer, stylist, service, start, start.plusHours(1)));
    }

    private String schedule(Stylist s) {
        return "/api/stylists/" + s.getId() + "/schedule";
    }

    // ---- who may view ----

    @Test
    void schedule_withoutToken_returns401() throws Exception {
        mvc.perform(get(schedule(ninoProfile)).param("date", day.toString())).andExpect(status().isUnauthorized());
    }

    @Test
    void schedule_asRegularCustomer_returns403() throws Exception {
        mvc.perform(get(schedule(ninoProfile)).param("date", day.toString()).header("Authorization", bearer(customer)))
                .andExpect(status().isForbidden());
    }

    @Test
    void schedule_asADifferentStylist_returns403() throws Exception {
        book(ninoProfile, day.atTime(10, 0));

        mvc.perform(get(schedule(ninoProfile)).param("date", day.toString()).header("Authorization", bearer(lela)))
                .andExpect(status().isForbidden());
    }

    @Test
    void schedule_asTheStylist_returnsOnlyThatDaysActiveAppointments_earliestFirst() throws Exception {
        Appointment late = book(ninoProfile, day.atTime(15, 0));
        Appointment early = book(ninoProfile, day.atTime(9, 0));
        Appointment cancelled = book(ninoProfile, day.atTime(12, 0));
        cancelled.cancel();
        appointmentRepository.save(cancelled);
        book(ninoProfile, day.plusDays(1).atTime(10, 0));   // another day
        book(lelaProfile, day.atTime(10, 0));               // another stylist

        mvc.perform(get(schedule(ninoProfile)).param("date", day.toString()).header("Authorization", bearer(nino)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(early.getId()))
                .andExpect(jsonPath("$[1].id").value(late.getId()))
                .andExpect(jsonPath("$[0].customerName").value("Ana"))
                .andExpect(jsonPath("$[0].serviceName").value(service.getName()));
    }

    @Test
    void schedule_neverExposesTheCustomersEmail() throws Exception {
        book(ninoProfile, day.atTime(10, 0));

        mvc.perform(get(schedule(ninoProfile)).param("date", day.toString()).header("Authorization", bearer(nino)))
                .andExpect(content().string(not(containsString(customer.getEmail()))))
                .andExpect(content().string(not(containsString("email"))));
    }

    @Test
    void schedule_asAdmin_canViewAnyStylist() throws Exception {
        book(lelaProfile, day.atTime(10, 0));

        mvc.perform(get(schedule(lelaProfile)).param("date", day.toString()).header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void schedule_ofMissingStylist_returns404() throws Exception {
        mvc.perform(get("/api/stylists/999999999/schedule").header("Authorization", bearer(admin)))
                .andExpect(status().isNotFound());
    }

    // ---- who am I ----

    @Test
    void stylistsMine_returnsTheLinkedProfile() throws Exception {
        mvc.perform(get("/api/stylists/mine").header("Authorization", bearer(nino)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ninoProfile.getId()));
    }

    @Test
    void stylistsMine_forAnAccountWithoutAProfile_returns404() throws Exception {
        mvc.perform(get("/api/stylists/mine").header("Authorization", bearer(customer)))
                .andExpect(status().isNotFound());
    }

    // ---- admin links accounts ----

    @Test
    void admin_linkingAnAccount_makesItAStylist_andUnlinkingDemotesIt() throws Exception {
        Stylist fresh = stylistRepository.save(new Stylist("Fresh-" + System.nanoTime()));

        mvc.perform(put("/api/admin/stylists/" + fresh.getId() + "/account").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + customer.getEmail() + "\"}"))
                .andExpect(status().isNoContent());
        assertThat(customerRepository.findById(customer.getId()).orElseThrow().getRole()).isEqualTo(Role.STYLIST);
        assertThat(stylistRepository.findById(fresh.getId()).orElseThrow().getAccountId()).isEqualTo(customer.getId());

        mvc.perform(delete("/api/admin/stylists/" + fresh.getId() + "/account").header("Authorization", bearer(admin)))
                .andExpect(status().isNoContent());
        assertThat(customerRepository.findById(customer.getId()).orElseThrow().getRole()).isEqualTo(Role.CUSTOMER);
        assertThat(stylistRepository.findById(fresh.getId()).orElseThrow().getAccountId()).isNull();
    }

    @Test
    void admin_linkingAnAdminAccount_keepsTheAdminRole() throws Exception {
        Stylist fresh = stylistRepository.save(new Stylist("Owner-" + System.nanoTime()));

        mvc.perform(put("/api/admin/stylists/" + fresh.getId() + "/account").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + admin.getEmail() + "\"}"))
                .andExpect(status().isNoContent());

        assertThat(customerRepository.findById(admin.getId()).orElseThrow().getRole()).isEqualTo(Role.ADMIN);
    }

    @Test
    void admin_linkingAnAccountAlreadyUsedByAnotherStylist_returns409() throws Exception {
        Stylist other = stylistRepository.save(new Stylist("Other-" + System.nanoTime()));

        mvc.perform(put("/api/admin/stylists/" + other.getId() + "/account").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + nino.getEmail() + "\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void admin_linkingAnUnknownEmail_returns404() throws Exception {
        mvc.perform(put("/api/admin/stylists/" + ninoProfile.getId() + "/account").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"nobody@example.com\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void regularCustomer_cannotLinkAccounts() throws Exception {
        mvc.perform(put("/api/admin/stylists/" + ninoProfile.getId() + "/account").header("Authorization", bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + customer.getEmail() + "\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void deletingAStylist_demotesTheirLinkedAccount() throws Exception {
        mvc.perform(delete("/api/admin/stylists/" + lelaProfile.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().isNoContent());

        assertThat(customerRepository.findById(lela.getId()).orElseThrow().getRole()).isEqualTo(Role.CUSTOMER);
    }
}
