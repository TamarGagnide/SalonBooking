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
import java.time.temporal.TemporalAdjusters;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** SALON-10 / SALON-11 and the NFR-04 rule that administrative functions are admin-only. */
@SpringBootTest
@AutoConfigureMockMvc
class AdminIntegrationTest {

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

    private String adminToken;
    private String customerToken;
    private Customer customer;

    @BeforeEach
    void setUp() {
        long n = System.nanoTime();
        Customer admin = customerRepository.save(new Customer(
                "Boss", "admin-" + n + "@example.com", passwordEncoder.encode("secret-secret"), Role.ADMIN));
        customer = customerRepository.save(new Customer(
                "Ana", "ana-" + n + "@example.com", passwordEncoder.encode("secret-secret")));
        adminToken = "Bearer " + tokenService.issue(admin);
        customerToken = "Bearer " + tokenService.issue(customer);
    }

    private static String serviceJson(String name, int minutes, String price) {
        return "{\"name\":\"" + name + "\",\"nameKa\":\"ქართ\",\"durationMinutes\":" + minutes + ",\"price\":" + price + "}";
    }

    private static final String WEEK_HOURS = """
            [{"dayOfWeek":"MONDAY","startTime":"09:00","endTime":"12:00"},
             {"dayOfWeek":"MONDAY","startTime":"13:00","endTime":"17:00"},
             {"dayOfWeek":"TUESDAY","startTime":"10:00","endTime":"14:00"}]
            """;

    // ---- who may call it ----

    @Test
    void adminEndpoints_withoutToken_return401() throws Exception {
        mvc.perform(post("/api/admin/services").contentType(MediaType.APPLICATION_JSON)
                        .content(serviceJson("Cut", 30, "10")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminEndpoints_asRegularCustomer_return403_andChangeNothing() throws Exception {
        String uniqueName = "Sneaky-" + System.nanoTime();
        mvc.perform(post("/api/admin/services").header("Authorization", customerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(serviceJson(uniqueName, 30, "10")))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/stylists/1/working-hours").header("Authorization", customerToken)
                        .contentType(MediaType.APPLICATION_JSON).content("[]"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/services"))
                .andExpect(jsonPath("$[*].name", not(hasItem(uniqueName))));
    }

    @Test
    void loginResponse_includesTheRole() throws Exception {
        Customer boss = customerRepository.findAll().stream()
                .filter(c -> c.getRole() == Role.ADMIN).findFirst().orElseThrow();
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + boss.getEmail() + "\",\"password\":\"secret-secret\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));
    }

    // ---- SALON-10: services ----

    @Test
    void admin_canCreateUpdateAndDeleteAService() throws Exception {
        String name = "Treatment-" + System.nanoTime();
        String created = mvc.perform(post("/api/admin/services").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(serviceJson(name, 45, "55.50")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(name))
                .andExpect(jsonPath("$.durationMinutes").value(45))
                .andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(created.replaceAll(".*\"id\":(\\d+).*", "$1"));

        mvc.perform(get("/api/services")).andExpect(jsonPath("$[*].name", hasItem(name)));

        mvc.perform(put("/api/admin/services/" + id).header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(serviceJson(name + "-v2", 60, "60")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(name + "-v2"))
                .andExpect(jsonPath("$.durationMinutes").value(60));

        mvc.perform(delete("/api/admin/services/" + id).header("Authorization", adminToken))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/services")).andExpect(jsonPath("$[*].name", not(hasItem(name + "-v2"))));
    }

    @Test
    void invalidService_isRejectedWith400() throws Exception {
        mvc.perform(post("/api/admin/services").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(serviceJson("", 30, "10")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/admin/services").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(serviceJson("Cut", 1, "10")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/admin/services").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(serviceJson("Cut", 30, "-5")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void deletingAServiceThatHasAppointments_returns409_andKeepsIt() throws Exception {
        Stylist stylist = stylistRepository.save(new Stylist("S-" + System.nanoTime()));
        SalonService inUse = salonServiceRepository.save(new SalonService("InUse-" + System.nanoTime(), 30, BigDecimal.TEN));
        LocalDateTime start = LocalDate.now().plusWeeks(2).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY)).atTime(10, 0);
        appointmentRepository.save(new Appointment(customer, stylist, inUse, start, start.plusMinutes(30)));

        mvc.perform(delete("/api/admin/services/" + inUse.getId()).header("Authorization", adminToken))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/services")).andExpect(jsonPath("$[*].id", hasItem(inUse.getId().intValue())));
    }

    @Test
    void deletingMissingService_returns404() throws Exception {
        mvc.perform(delete("/api/admin/services/999999999").header("Authorization", adminToken))
                .andExpect(status().isNotFound());
    }

    // ---- stylists ----

    @Test
    void admin_canCreateRenameAndDeleteAStylist() throws Exception {
        String created = mvc.perform(post("/api/admin/stylists").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Lela\",\"nameKa\":\"ლელა\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(created.replaceAll(".*\"id\":(\\d+).*", "$1"));

        mvc.perform(put("/api/admin/stylists/" + id).header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Lela K\",\"nameKa\":\"ლელა\"}"))
                .andExpect(jsonPath("$.name").value("Lela K"));

        mvc.perform(delete("/api/admin/stylists/" + id).header("Authorization", adminToken))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/admin/stylists/" + id + "/working-hours").header("Authorization", adminToken))
                .andExpect(status().isNotFound());
    }

    // ---- SALON-11: working hours ----

    @Test
    void admin_canReplaceWorkingHours_andAvailabilityFollows() throws Exception {
        Stylist stylist = stylistRepository.save(new Stylist("Hours-" + System.nanoTime()));
        LocalDate monday = LocalDate.now().plusWeeks(2).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));

        mvc.perform(put("/api/admin/stylists/" + stylist.getId() + "/working-hours")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(WEEK_HOURS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].dayOfWeek").value("MONDAY"));

        // inside the morning shift: available. During the lunch gap: not.
        mvc.perform(get("/api/stylists/" + stylist.getId() + "/availability")
                        .param("startTime", monday.atTime(10, 0).toString())
                        .param("endTime", monday.atTime(11, 0).toString()))
                .andExpect(jsonPath("$.available").value(true));
        mvc.perform(get("/api/stylists/" + stylist.getId() + "/availability")
                        .param("startTime", monday.atTime(12, 0).toString())
                        .param("endTime", monday.atTime(13, 0).toString()))
                .andExpect(jsonPath("$.available").value(false));

        // replacing again really replaces: an empty schedule closes the stylist
        mvc.perform(put("/api/admin/stylists/" + stylist.getId() + "/working-hours")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("[]"))
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/stylists/" + stylist.getId() + "/availability")
                        .param("startTime", monday.atTime(10, 0).toString())
                        .param("endTime", monday.atTime(11, 0).toString()))
                .andExpect(jsonPath("$.available").value(false));
    }

    @Test
    void overlappingOrBackwardsWorkingHours_areRejectedWith400_andKeepTheOldSchedule() throws Exception {
        Stylist stylist = stylistRepository.save(new Stylist("Keep-" + System.nanoTime()));
        mvc.perform(put("/api/admin/stylists/" + stylist.getId() + "/working-hours")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(WEEK_HOURS))
                .andExpect(status().isOk());

        String overlapping = """
                [{"dayOfWeek":"MONDAY","startTime":"09:00","endTime":"13:00"},
                 {"dayOfWeek":"MONDAY","startTime":"12:00","endTime":"17:00"}]""";
        String backwards = "[{\"dayOfWeek\":\"MONDAY\",\"startTime\":\"17:00\",\"endTime\":\"09:00\"}]";
        for (String bad : new String[]{overlapping, backwards}) {
            mvc.perform(put("/api/admin/stylists/" + stylist.getId() + "/working-hours")
                            .header("Authorization", adminToken)
                            .contentType(MediaType.APPLICATION_JSON).content(bad))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get("/api/admin/stylists/" + stylist.getId() + "/working-hours")
                        .header("Authorization", adminToken))
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void workingHoursOfMissingStylist_return404() throws Exception {
        mvc.perform(put("/api/admin/stylists/999999999/working-hours").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("[]"))
                .andExpect(status().isNotFound());
    }
}
