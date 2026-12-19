package pt.ua.tqs.omnicampus.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .cors(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(e -> e
                .authenticationEntryPoint((request, response, ex) -> {
                    response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer"); // RFC 7235: every 401 names its scheme
                    writeProblem(response, HttpStatus.UNAUTHORIZED, "Authentication required");
                })
                .accessDeniedHandler((request, response, ex) ->
                    writeProblem(response, HttpStatus.FORBIDDEN, "Access denied")))
            .authorizeHttpRequests(auth -> auth
                // sendError forwards to /error, where the JWT filter has not run
                .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                // Public endpoints
                .requestMatchers("/api/auth/**").permitAll()
                // The deploy check and the availability probe (SCRUM-20). Only this endpoint and /actuator/prometheus
                // are exposed, and both are public (QA Manual, monitoring)
                .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                // Aggregate measures for the Prometheus scraper on the VM (SCRUM-85); no personal data, routes as patterns
                .requestMatchers(HttpMethod.GET, "/actuator/prometheus").permitAll()
                // KPIs and technology metrics of the client backoffice (SCRUM-83, SCRUM-85)
                .requestMatchers("/api/kpis", "/api/kpis/**").hasAnyRole("CLIENT_MANAGER", "ADMIN")
                .requestMatchers("/swagger-ui/**", "/v3/api-docs/**", "/swagger-ui.html").permitAll()
                // The pages of the SPA (SpaController): a link or a reload carries no token, so the page decides; the
                // data stays behind the rules of /api
                .requestMatchers("/", "/index.html", "/assets/**", "/favicon.ico", "/robots.txt", "/logo.png",
                    "/logo-dark.png", "/fonts/**", "/login", "/register", "/map", "/activity", "/plans", "/problems",
                    "/profile", "/terminals/*", "/home/*", "/operator/*", "/technician/*", "/client/*").permitAll()
                // Role-based access control per area
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                // Account management (SCRUM-69): admins only
                .requestMatchers("/api/users", "/api/users/**").hasRole("ADMIN")
                .requestMatchers("/api/operator/**").hasAnyRole("OPERATOR", "TECHNICIAN", "ADMIN")
                // Priority claims are visible only to the user and the client manager (BR-03), never to an admin
                .requestMatchers("/api/client/priority-claims/**").hasRole("CLIENT_MANAGER")
                // The rules of use belong to the client manager alone (BR-33)
                .requestMatchers("/api/rules/**").hasRole("CLIENT_MANAGER")
                .requestMatchers("/api/client/**").hasAnyRole("CLIENT_MANAGER", "ADMIN")
                // Only end users have their own profile and priority claims (SCRUM-67)
                .requestMatchers("/api/me", "/api/me/**").hasRole("END_USER")
                // Everyone reads terminals; only operators and admins write
                .requestMatchers(HttpMethod.GET, "/api/terminals/**").authenticated()
                .requestMatchers("/api/terminals/**").hasAnyRole("OPERATOR", "ADMIN")
                // Bikes are registered and managed by operators and admins
                .requestMatchers("/api/bikes/**").hasAnyRole("OPERATOR", "ADMIN")
                // Only end users reserve bikes (SCRUM-45); reading reservations is checked per user in the controller
                .requestMatchers(HttpMethod.POST, "/api/reservations/**").hasRole("END_USER")
                // Only end users ride (SCRUM-46); everyone reads only their own rides
                .requestMatchers(HttpMethod.POST, "/api/rides/**").hasRole("END_USER")
                .requestMatchers(HttpMethod.PATCH, "/api/rides/**").hasRole("END_USER")
                // Only end users subscribe to plans (SCRUM-51); everyone reads only their own plans
                .requestMatchers(HttpMethod.POST, "/api/plans/**").hasRole("END_USER")
                // Only end users answer the offer made to them (SCRUM-56) and leave the waiting list (SCRUM-86)
                .requestMatchers(HttpMethod.POST, "/api/offers/**", "/api/waiting-list-requests/**").hasRole("END_USER")
                // Only end users pay their fines (SCRUM-61)
                .requestMatchers(HttpMethod.POST, "/api/fines/*/payment").hasRole("END_USER")
                // BR-24: the client manager alone decides on the contests of fines (SCRUM-63), so an admin gets 403 here
                .requestMatchers("/api/fines/contests", "/api/fines/*/contest/decision").hasRole("CLIENT_MANAGER")
                // Fines are the end user's own (Product Specification 5); the no-show standing is part of them (BR-21)
                .requestMatchers("/api/fines", "/api/fines/**").hasRole("END_USER")
                // Operators and admins open maintenance tickets (SCRUM-76); technicians work on them
                .requestMatchers(HttpMethod.POST, "/api/tickets").hasAnyRole("OPERATOR", "ADMIN")
                .requestMatchers(HttpMethod.PATCH, "/api/tickets/*/assignee").hasAnyRole("OPERATOR", "ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/tickets/work-list").hasRole("TECHNICIAN")
                // The operator's queue of open tickets by SLA flag (SCRUM-79) and whom to assign them to (SCRUM-77)
                .requestMatchers(HttpMethod.GET, "/api/tickets/queue", "/api/tickets/technicians").hasAnyRole("OPERATOR", "ADMIN")
                // The tickets of a bike (SCRUM-82), for the operator and the technicians who repair them
                .requestMatchers(HttpMethod.GET, "/api/tickets").hasAnyRole("OPERATOR", "TECHNICIAN", "ADMIN")
                // BR-31 narrows the area: only a technician closes a ticket, and the service refuses one assigned to
                // another technician, so an admin gets 403 here too (AGENTS.md, as with priority claims)
                .requestMatchers(HttpMethod.PATCH, "/api/tickets/*/close").hasRole("TECHNICIAN")
                .requestMatchers("/api/tickets/**").hasAnyRole("OPERATOR", "TECHNICIAN", "ADMIN")
                .anyRequest().authenticated()
            )
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    // shortcut: detail is concatenated unescaped, so callers pass only fixed strings without quotes or backslashes
    private static void writeProblem(HttpServletResponse response, HttpStatus status, String detail)
        throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"title\":\"" + status.getReasonPhrase() + "\",\"status\":"
            + status.value() + ",\"detail\":\"" + detail + "\"}");
    }
}
