package pt.ua.tqs.omnicampus.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Every page of the SPA can be opened directly, by a link or a reload, without a token: the browser sends none on a
 * page load (the token lives in sessionStorage), so the server must hand over the SPA and let the page decide. The
 * data stays behind the API's own rules. SCRUM-26 found a terminal's page answering 401 when opened directly.
 */
class SpaRoutesIT extends AbstractOmniCampusIT {

    @Autowired
    private MockMvc mvc;

    @ParameterizedTest(name = "{0}")
    @DisplayName("A page of the SPA opened directly, without a token, is the SPA")
    @ValueSource(strings = {"/login", "/register", "/map", "/activity", "/problems", "/terminals/any-terminal",
        "/home/end-user"})
    void testPageOpenedDirectly(String path) throws Exception {
        mvc.perform(get(path))
            .andExpect(status().isOk())
            .andExpect(forwardedUrl("/index.html"));
    }

    @Test
    @DisplayName("robots.txt is public: a crawler is not asked to log in")
    void testRobotsIsPublic() throws Exception {
        // The file comes with the build of the SPA, so without one the answer is 404, never 401.
        int status = mvc.perform(get("/robots.txt")).andReturn().getResponse().getStatus();

        assertThat(status).isIn(200, 404);
    }
}
