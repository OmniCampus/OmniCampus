package pt.ua.tqs.omnicampus.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.ua.tqs.omnicampus.domain.CampusNode;
import pt.ua.tqs.omnicampus.repository.CampusNodeRepository;

@RestController
@RequestMapping("/api")
public class CampusController {

    private final CampusNodeRepository repository;

    public CampusController(CampusNodeRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of(
            "status", "UP",
            "message", "OmniCampus API is operational"
        ));
    }

    @GetMapping("/nodes")
    public ResponseEntity<List<CampusNode>> getNodes() {
        return ResponseEntity.ok(repository.findAll());
    }

    @GetMapping("/admin/dashboard")
    public ResponseEntity<Map<String, String>> adminDashboard() {
        return ResponseEntity.ok(Map.of("scope", "ADMIN_ONLY", "message", "Welcome Admin"));
    }

    @GetMapping("/operator/fleet")
    public ResponseEntity<Map<String, String>> operatorFleet() {
        return ResponseEntity.ok(Map.of("scope", "OPERATOR_OR_TECHNICIAN", "message", "Fleet status"));
    }

    @GetMapping("/client/overview")
    public ResponseEntity<Map<String, String>> clientOverview() {
        return ResponseEntity.ok(Map.of("scope", "CLIENT_MANAGER", "message", "Client overview"));
    }

    @GetMapping("/user/bookings")
    public ResponseEntity<Map<String, String>> userBookings() {
        return ResponseEntity.ok(Map.of("scope", "USER", "message", "User Bookings"));
    }
}
