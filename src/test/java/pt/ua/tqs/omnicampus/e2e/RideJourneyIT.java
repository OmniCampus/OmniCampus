package pt.ua.tqs.omnicampus.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.SelectOption;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.integration.ApiFixture;
import pt.ua.tqs.omnicampus.integration.MutableClock;
import pt.ua.tqs.omnicampus.integration.PostgresTestContainer;
import pt.ua.tqs.omnicampus.integration.TestClockConfig;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/**
 * SCRUM-26: the core flow of a ride (QA Manual 4.1) through the SPA served by Spring on a real port: the end user
 * reserves a bike, rides it to another terminal and pays a fine. The fleet is created through the API, as in the
 * integration tests. Needs {@code npm run build} in frontend/ first.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class RideJourneyIT {

    private static final String PASSWORD = "securepassword123";

    private static Playwright playwright;
    private static Browser browser;

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", PostgresTestContainer::jdbcUrl);
        registry.add("spring.datasource.username", PostgresTestContainer::username);
        registry.add("spring.datasource.password", PostgresTestContainer::password);
    }

    @LocalServerPort
    private int port;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtTokenProvider tokens;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private TerminalRepository terminals;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private MutableClock clock;

    private ApiFixture api;
    private BrowserContext context;
    private Page page;

    private String fromId;
    private String toName;
    private String bikeId;
    private AppUser rider;

    @BeforeAll
    static void launchBrowser() {
        if (!new ClassPathResource("static/index.html").exists()) {
            throw new IllegalStateException("SPA not built: run npm run build in frontend/");
        }
        playwright = Playwright.create();
        BrowserType.LaunchOptions options = new BrowserType.LaunchOptions();
        // Machines where Playwright's bundled Chromium cannot run (NixOS) point at a system Chromium.
        String chromium = System.getenv("OMNICAMPUS_CHROMIUM");
        if (chromium != null && !chromium.isBlank()) {
            options.setExecutablePath(Path.of(chromium));
        }
        browser = playwright.chromium().launch(options);
    }

    @AfterAll
    static void closeBrowser() {
        if (playwright != null) {
            playwright.close();
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        api = new ApiFixture(mvc, tokens, jdbc, users);
        fromId = api.terminal(4);
        toName = terminals.findById(api.terminal(4)).orElseThrow().getName();
        bikeId = api.availableBike(fromId);

        context = browser.newContext();
        page = context.newPage();
    }

    @AfterEach
    void closePage() {
        clock.reset();
        context.close();
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private void logInAsEndUser() {
        String email = "journey." + UUID.randomUUID() + "@uvs.example";
        rider = users.save(new AppUser(UUID.randomUUID().toString(), email, passwordEncoder.encode(PASSWORD),
            "Journey User", Role.END_USER));
        page.navigate(url("/login"));
        page.getByLabel("Email").fill(email);
        page.getByLabel("Password").fill(PASSWORD);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Sign in")).click();
        // The end user's home is the activity dashboard (SCRUM-68)
        assertThat(page).hasURL(url("/activity"));
    }

    private Locator button(String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name));
    }

    /** Reserves the only bike of the terminal from its page and goes to the activity dashboard. */
    private void reserveTheBike() {
        page.navigate(url("/terminals/" + fromId));
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(Pattern.compile("^Reserve "))).click();
        button("Confirm reservation").click();
        assertThat(page.getByText("Reservation confirmed for")).isVisible();
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Go to my activity")).click();
        assertThat(page).hasURL(url("/activity"));
    }

    @Test
    @DisplayName("The end user reserves a bike, starts the ride, docks at another terminal and finds it in past rides")
    void testReserveAndRide() throws Exception {
        logInAsEndUser();
        reserveTheBike();
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Reservation"))).isVisible();

        // The form proposes a start in 5 minutes, and a reserved ride cannot start before it. The server decides:
        // moving its clock and reloading the dashboard makes the reservation start.
        clock.set(Instant.now().plus(Duration.ofMinutes(6)));
        page.reload();
        button("Start ride").click();
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Ride in progress"))).isVisible();
        page.getByLabel("Dock at").selectOption(new SelectOption().setLabel(toName));
        button("End ride").click();

        assertThat(page.getByText("You have no ride or reservation in progress.")).isVisible();
        Locator rides = page.getByRole(AriaRole.TABLE, new Page.GetByRoleOptions().setName("Past rides"));
        assertThat(rides.getByRole(AriaRole.ROW)).hasCount(2);
        assertThat(rides).containsText(toName);
        assertThat(rides).containsText("no fine");
        assertEquals("AVAILABLE", api.bikeState(bikeId));
    }

    @Test
    @DisplayName("The end user cancels a reservation, and the bike can be reserved again at its terminal")
    void testCancelReservation() {
        logInAsEndUser();
        reserveTheBike();

        button("Cancel reservation").click();

        assertThat(page.getByText("You have no ride or reservation in progress.")).isVisible();
        page.navigate(url("/terminals/" + fromId));
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(Pattern.compile("^Reserve "))))
            .isVisible();
    }

    @Test
    @DisplayName("An unpaid fine stops a reservation until the end user pays it, registering a card on the way")
    void testPayFineThenReserve() {
        logInAsEndUser();
        // As if a ride had ended late (BR-19): a journey cannot wait for a real overtime.
        jdbc.update("INSERT INTO fines (id, user_id, type, amount, reason, status, created_at)"
            + " VALUES (?, ?, 'OVERTIME', 1.50, 'overtime of 30 minutes', 'UNPAID', now())", UUID.randomUUID().toString(),
            rider.getId());

        page.navigate(url("/terminals/" + fromId));
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(Pattern.compile("^Reserve "))).click();
        button("Confirm reservation").click();
        assertThat(page.getByRole(AriaRole.ALERT)).containsText("unpaid fines");

        page.navigate(url("/activity"));
        button("Pay the fine of 1.50 EUR for overtime of 30 minutes").click();
        page.getByLabel("Payment card token").fill("tok_journey");
        button("Confirm payment").click();
        assertThat(page.getByText("Fine paid: 1.50 EUR")).isVisible();

        reserveTheBike();
        assertThat(button("Start ride")).isVisible();
    }
}
