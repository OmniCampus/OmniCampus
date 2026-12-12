package pt.ua.tqs.omnicampus.analytics.infrastructure;

import java.io.IOException;
import java.time.Duration;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import pt.ua.tqs.omnicampus.analytics.application.RequestMetrics;

/**
 * Records every API request with its route, status and time taken (SCRUM-85). The route is the mapped pattern
 * ("GET /api/bikes/{id}"), so ids never reach the metrics. It runs before every other filter, so the time includes the
 * security checks, and the requests they refuse are counted too, as "unmapped": they never reach a route.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestTimingFilter extends OncePerRequestFilter {

    private final RequestMetrics metrics;

    public RequestTimingFilter(RequestMetrics metrics) {
        this.metrics = metrics;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        long start = System.nanoTime();
        int status = HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
        try {
            chain.doFilter(request, response);
            status = response.getStatus();
        } finally {
            Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
            String route = request.getMethod() + " " + (pattern == null ? "unmapped" : pattern);
            metrics.record(route, status, Duration.ofNanos(System.nanoTime() - start));
        }
    }
}
