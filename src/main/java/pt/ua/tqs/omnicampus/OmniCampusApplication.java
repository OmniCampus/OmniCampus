package pt.ua.tqs.omnicampus;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
public class OmniCampusApplication {

    public static void main(String[] args) {
        SpringApplication.run(OmniCampusApplication.class, args);
    }
}
