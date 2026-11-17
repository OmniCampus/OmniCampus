package pt.ua.tqs.omnicampus;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class OmniCampusApplication {

    public static void main(String[] args) {
        SpringApplication.run(OmniCampusApplication.class, args);

        // Temporary test to verify SonarQube blocking quality gate
        String password = "mySuperSecretPassword123";
    }
}
