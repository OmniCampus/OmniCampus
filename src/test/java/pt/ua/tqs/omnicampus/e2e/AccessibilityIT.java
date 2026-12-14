package pt.ua.tqs.omnicampus.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

import com.deque.html.axecore.playwright.AxeBuilder;
import com.deque.html.axecore.results.AxeResults;
import com.deque.html.axecore.results.Rule;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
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
 * T8 (QA Manual 3.4, SCRUM-27): axe-core checks each core page of the SPA against WCAG 2.1 A and AA, and the build
 * fails on a serious or critical violation. Minor and moderate ones are left to the review. Needs
 * {@code npm run build} in frontend/ first.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccessibilityIT {

    private static final String PASSWORD = "securepassword123";
    private static final List<String> WCAG_21_AA = List.of("wcag2a", "wcag2aa", "wcag21a", "wcag21aa");
    private static final Set<String> BLOCKING = Set.of("serious", "critical");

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

    private BrowserContext context;
    private Page page;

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
    void openPage() {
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
        String email = "a11y." + UUID.randomUUID() + "@uvs.example";
        users.save(new AppUser(UUID.randomUUID().toString(), email, passwordEncoder.encode(PASSWORD), "A11y User",
            Role.END_USER));
        page.navigate(url("/login"));
        page.getByLabel("Email").fill(email);
        page.getByLabel("Password").fill(PASSWORD);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Sign in")).click();
        // The end user's home is the activity dashboard (SCRUM-68)
        assertThat(page).hasURL(url("/activity"));
    }

    /** The serious and critical WCAG 2.1 AA violations of the page as it is now, one line each. */
    private List<String> blockingViolations() {
        AxeResults results = new AxeBuilder(page).withTags(WCAG_21_AA).analyze();
        return results.getViolations().stream()
            .filter(rule -> BLOCKING.contains(rule.getImpact()))
            .map(AccessibilityIT::describe)
            .toList();
    }

    private static String describe(Rule rule) {
        String where = rule.getNodes().stream().map(node -> String.valueOf(node.getTarget()))
            .collect(Collectors.joining(", "));
        return rule.getImpact() + " " + rule.getId() + ": " + rule.getHelp() + " at " + where;
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("The pages a visitor sees have no serious or critical WCAG 2.1 AA violation")
    @ValueSource(strings = {"/login", "/register"})
    void testVisitorPages(String path) {
        page.navigate(url(path));
        assertThat(page.getByRole(AriaRole.BUTTON).first()).isVisible();

        assertThat(blockingViolations()).isEmpty();
    }

    @Test
    @DisplayName("The end user's home, the activity dashboard, has no serious or critical WCAG 2.1 AA violation")
    void testHome() {
        logInAsEndUser();
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Now"))).isVisible();

        assertThat(blockingViolations()).isEmpty();
    }

    @Test
    @DisplayName("The map with its list of terminals has no serious or critical WCAG 2.1 AA violation")
    void testMap() throws Exception {
        String terminal = new ApiFixture(mvc, tokens, jdbc, users).terminal(4);
        String name = terminals.findById(terminal).orElseThrow().getName();
        logInAsEndUser();

        page.navigate(url("/map"));
        assertThat(page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Bikes at " + name)))
            .isVisible();

        assertThat(blockingViolations()).isEmpty();
    }

    @Test
    @DisplayName("A terminal's page with its bikes has no serious or critical WCAG 2.1 AA violation")
    void testTerminal() throws Exception {
        ApiFixture api = new ApiFixture(mvc, tokens, jdbc, users);
        String terminal = api.terminal(4);
        api.availableBike(terminal);
        logInAsEndUser();

        page.navigate(url("/terminals/" + terminal));
        assertThat(page.getByRole(AriaRole.TABLE)).isVisible();

        assertThat(blockingViolations()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("The other pages of the end user have no serious or critical WCAG 2.1 AA violation")
    @ValueSource(strings = {"/plans", "/profile"})
    void testEndUserPages(String path) {
        logInAsEndUser();

        page.navigate(url(path));
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setLevel(1))).isVisible();

        assertThat(blockingViolations()).isEmpty();
    }
}
