package pt.ua.tqs.omnicampus.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.AriaRole;

import pt.ua.tqs.omnicampus.domain.AppUser;
import pt.ua.tqs.omnicampus.domain.Role;
import pt.ua.tqs.omnicampus.integration.PostgresTestContainer;
import pt.ua.tqs.omnicampus.repository.AppUserRepository;

/** Logs in through the SPA served by Spring on a real port. Needs `npm run build` in frontend/ first. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class LoginJourneyIT {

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
    private AppUserRepository users;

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

    /** The end user's home is the activity dashboard (SCRUM-68); the staff roles still land on the placeholder. */
    private static String homePath(Role role) {
        return role == Role.END_USER ? "/activity" : "/home/" + role.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    private static String homeHeading(Role role) {
        return switch (role) {
            case END_USER -> "My activity";
            case OPERATOR -> "Operator area";
            case TECHNICIAN -> "Technician area";
            case CLIENT_MANAGER -> "Client manager area";
            case ADMIN -> "Admin area";
        };
    }

    private String account(Role role) {
        String email = "journey." + UUID.randomUUID() + "@uvs.example";
        users.save(new AppUser(UUID.randomUUID().toString(), email, passwordEncoder.encode(PASSWORD), "Journey User", role));
        return email;
    }

    private void logIn(String email, String password) {
        page.navigate(url("/login"));
        page.getByLabel("Email").fill(email);
        page.getByLabel("Password").fill(password);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Sign in")).click();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("Logging in with the correct password takes the user to the home page for their role")
    @EnumSource(Role.class)
    void testLoginRedirectsToRoleHome(Role role) {
        logIn(account(role), PASSWORD);

        assertThat(page).hasURL(url(homePath(role)));
        assertThat(page.getByRole(AriaRole.HEADING,
            new Page.GetByRoleOptions().setLevel(1).setName(homeHeading(role)))).isVisible();
    }

    @Test
    @DisplayName("A wrong password keeps the user on the login page with the invalid credentials message")
    void testWrongPassword() {
        logIn(account(Role.END_USER), "not-the-password");

        assertThat(page.getByRole(AriaRole.ALERT)).containsText("invalid credentials");
        assertThat(page).hasURL(url("/login"));
    }

    @Test
    @DisplayName("Logging out returns to the login page and the home page is no longer reachable")
    void testLogout() {
        logIn(account(Role.END_USER), PASSWORD);
        assertThat(page).hasURL(url(homePath(Role.END_USER)));

        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out")).click();
        assertThat(page).hasURL(url("/login"));

        page.navigate(url(homePath(Role.END_USER)));
        assertThat(page).hasURL(url("/login"));
    }

    @Test
    @DisplayName("A user who registers through the page can then log in and reaches the end user home")
    void testRegisterThenLogIn() {
        String email = "journey." + UUID.randomUUID() + "@uvs.example";
        page.navigate(url("/register"));
        page.getByLabel("Full name").fill("Ines Carvalho");
        page.getByLabel("Email").fill(email);
        page.getByLabel("Password").fill(PASSWORD);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create account")).click();
        assertThat(page.getByRole(AriaRole.STATUS)).containsText(email);

        logIn(email, PASSWORD);

        assertThat(page).hasURL(url(homePath(Role.END_USER)));
    }

    @Test
    @DisplayName("Registering with an email outside the allowed domains shows the rejection message")
    void testRegisterForeignDomain() {
        page.navigate(url("/register"));
        page.getByLabel("Full name").fill("Someone");
        page.getByLabel("Email").fill("someone." + UUID.randomUUID() + "@other.example");
        page.getByLabel("Password").fill(PASSWORD);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create account")).click();

        assertThat(page.getByRole(AriaRole.ALERT)).containsText("email domain not allowed");
    }

    @Test
    @DisplayName("A corrupt stored session does not stop a visitor from registering")
    void testCorruptSessionStillRegisters() {
        page.navigate(url("/register"));
        page.evaluate("sessionStorage.setItem('omnicampus.session', '{bad')");
        String email = "journey." + UUID.randomUUID() + "@uvs.example";
        page.getByLabel("Full name").fill("Ines Carvalho");
        page.getByLabel("Email").fill(email);
        page.getByLabel("Password").fill(PASSWORD);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create account")).click();

        assertThat(page.getByRole(AriaRole.STATUS)).containsText(email);
    }

    @Test
    @DisplayName("A session whose token has expired is dropped and the user is sent to the login page")
    void testExpiredSessionGoesToLogin() {
        String payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("{\"exp\":1}".getBytes(StandardCharsets.UTF_8));
        page.navigate(url("/login"));
        page.evaluate("token => sessionStorage.setItem('omnicampus.session',"
            + " JSON.stringify({token, email: 'old@uvs.example', role: 'END_USER'}))", "h." + payload + ".s");

        page.navigate(url(homePath(Role.END_USER)));

        assertThat(page).hasURL(url("/login"));
    }
}
