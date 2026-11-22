package pt.ua.tqs.omnicampus.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;

class RegistrationIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("Registration creates an END_USER account that can log in")
    void testSuccessfulRegistration() throws Exception {
        String body = mapper.writeValueAsString(Map.of(
            "email", "ines.carvalho@uvs.example",
            "fullName", "Ines Carvalho",
            "password", "securepassword123"
        ));

        mvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.email").value("ines.carvalho@uvs.example"))
            .andExpect(jsonPath("$.fullName").value("Ines Carvalho"))
            .andExpect(jsonPath("$.role").value("END_USER"));

        String loginBody = mapper.writeValueAsString(Map.of(
            "email", "ines.carvalho@uvs.example",
            "password", "securepassword123"
        ));

        mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginBody))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").isString());
    }
}
