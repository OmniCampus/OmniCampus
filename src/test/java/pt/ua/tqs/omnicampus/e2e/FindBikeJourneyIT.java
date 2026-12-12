package pt.ua.tqs.omnicampus.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.nio.file.Path;
import java.util.UUID;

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

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.integration.ApiFixture;
import pt.ua.tqs.omnicampus.integration.PostgresTestContainer;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;
import pt.ua.tqs.omnicampus.repository.TerminalRepository;
import pt.ua.tqs.omnicampus.security.JwtTokenProvider;

/**
 * SCRUM-26: the core flow "finding a bike" (QA Manual 4.1) through the SPA served by Spring on a real port, from the
 * end user's home to a terminal's bikes (US-02, US-03), with the mouse and with the keyboard (QA Manual 3.4). The
 * fleet is created through the API, as in the integration tests. Needs {@code npm run build} in frontend/ first.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FindBikeJourneyIT {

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

    private ApiFixture api;
    private BrowserContext context;
    private Page page;

    /** A terminal of 4 docks with an available bike and a bike charging below the battery threshold (BR-04). */
    private String terminalId;
    private String terminalName;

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
        terminalId = api.terminal(4);
        terminalName = terminals.findById(terminalId).orElseThrow().getName();
        api.availableBike(terminalId);
        String charging = api.availableBike(terminalId);
        // As if the simulator had reported it below the threshold, on its charger (BR-04, BR-10).
        jdbc.update("UPDATE bikes SET battery_pct = 10, charging = true WHERE id = ?", charging);

        context = browser.newContext();
        page = context.newPage();
    }

    @AfterEach
    void closePage() {
        context.close();
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private void logInAsEndUser() {
        String email = "journey." + UUID.randomUUID() + "@uvs.example";
        users.save(new AppUser(UUID.randomUUID().toString(), email, passwordEncoder.encode(PASSWORD), "Journey User",
            Role.END_USER));
        page.navigate(url("/login"));
        page.getByLabel("Email").fill(email);
        page.getByLabel("Password").fill(PASSWORD);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Sign in")).click();
        // The end user's home is the activity dashboard (SCRUM-68)
        assertThat(page).hasURL(url("/activity"));
    }

    private Locator bikesLink() {
        return page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Bikes at " + terminalName));
    }

    @Test
    @DisplayName("From the home page, the end user finds a terminal on the map and sees its bikes in words")
    void testFindBikeFromHome() {
        logInAsEndUser();

        page.locator("#main").getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("Find a bike")).click();
        assertThat(page).hasURL(url("/map"));
        // The list repeats the map in text (US-02): the charging bike is not offered, both bikes take a dock.
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions()
            .setName(terminalName + " available 1 bikes · 2 free docks"))).isVisible();

        bikesLink().click();

        assertThat(page).hasURL(url("/terminals/" + terminalId));
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setLevel(1).setName(terminalName))).isVisible();
        assertThat(page.getByText("2 of 4 docks free")).isVisible();
        Locator rows = page.getByRole(AriaRole.TABLE, new Page.GetByRoleOptions().setName("Bikes at " + terminalName))
            .getByRole(AriaRole.ROW);
        // The header and the two bikes, the one that can be taken first (US-03).
        assertThat(rows).hasCount(3);
        assertThat(rows.nth(1)).containsText("e-bike");
        assertThat(rows.nth(1)).containsText("80%");
        assertThat(rows.nth(1)).containsText("available");
        assertThat(rows.nth(2)).containsText("10%");
        assertThat(rows.nth(2)).containsText("charging: battery too low to reserve");
    }

    @Test
    @DisplayName("With the keyboard only, the end user opens a terminal's bikes and lands on its name")
    void testFindBikeWithKeyboard() {
        logInAsEndUser();
        page.navigate(url("/map"));

        bikesLink().focus();
        page.keyboard().press("Enter");

        // The details page moves the focus to the terminal's name, so a screen reader starts there (QA Manual 3.4).
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setLevel(1).setName(terminalName))).isFocused();
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Back to the map")).focus();
        page.keyboard().press("Enter");
        assertThat(page).hasURL(url("/map"));
    }

    @Test
    @DisplayName("A terminal's page opened directly, as from a shared link or a reload, shows its bikes")
    void testTerminalOpenedDirectly() {
        logInAsEndUser();

        page.navigate(url("/terminals/" + terminalId));

        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setLevel(1).setName(terminalName))).isVisible();
        assertThat(page.getByText("2 of 4 docks free")).isVisible();
    }

    @Test
    @DisplayName("A terminal that does not exist shows the not-found message instead of an empty page")
    void testUnknownTerminal() {
        logInAsEndUser();

        page.navigate(url("/terminals/" + UUID.randomUUID()));

        assertThat(page.getByRole(AriaRole.ALERT)).containsText("terminal not found");
    }

    @Test
    @DisplayName("A visitor who is not signed in is sent from the map to the login page")
    void testMapNeedsLogin() {
        page.navigate(url("/map"));

        assertThat(page).hasURL(url("/login"));
    }
}
