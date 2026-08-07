package com.assignment.shortener;

import com.assignment.shortener.config.InstantJacksonModule;
import com.assignment.shortener.controller.GlobalExceptionHandler;
import com.assignment.shortener.controller.ShortenerController;
import com.assignment.shortener.repository.LinkStore;
import com.assignment.shortener.service.AnalyticsService;
import com.assignment.shortener.service.ShortenerService;
import com.assignment.shortener.validation.ShortenRequestValidator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * MockMvc integration tests -- real Spring MVC request dispatch, real
 * argument resolution/binding, real JSON (de)serialization through the
 * actual Jackson converter, exercising the real ShortenerController and
 * GlobalExceptionHandler. Deliberately standalone setup (no full
 * ApplicationContext/XML) so these tests don't depend on embedded Tomcat
 * or the CGLIB-avoidance wiring in spring-mvc-config.xml -- MockMvc's
 * standaloneSetup builds the handler-mapping/adapter machinery directly,
 * which is the officially recommended pattern for controller-focused
 * tests exactly like these.
 */
class ShortenerControllerMockMvcTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        LinkStore store = new LinkStore(null);
        store.init();
        ShortenerService shortenerService = new ShortenerService(store);
        AnalyticsService analyticsService = new AnalyticsService(store);
        ShortenRequestValidator validator = new ShortenRequestValidator();

        ShortenerController controller = new ShortenerController(
                shortenerService, analyticsService, validator, "http://localhost:8080");

        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new InstantJacksonModule());
        MappingJackson2HttpMessageConverter converter = new MappingJackson2HttpMessageConverter(mapper);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(converter)
                .build();
    }

    @Test
    void healthReturnsOk() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk());
    }

    @Test
    void shortenAndRedirect() throws Exception {
        String body = "{\"longUrl\": \"https://example.com/page\"}";

        String response = mockMvc.perform(post("/api/shorten")
                        .contentType("application/json").content(body))
                .andExpect(status().isCreated())
                                .andReturn().getResponse().getContentAsString();

        String code = response.split("\"code\":\"")[1].split("\"")[0];
        assertCodeLength(code);

        mockMvc.perform(get("/" + code))
                .andExpect(status().isFound());
    }

    @Test
    void shortenRejectsBadUrl() throws Exception {
        mockMvc.perform(post("/api/shorten")
                        .contentType("application/json").content("{\"longUrl\": \"not-a-url\"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void customAliasConflictReturns409() throws Exception {
        mockMvc.perform(post("/api/shorten").contentType("application/json")
                .content("{\"longUrl\": \"https://a.com\", \"customAlias\": \"team\"}"));
        mockMvc.perform(post("/api/shorten").contentType("application/json")
                        .content("{\"longUrl\": \"https://b.com\", \"customAlias\": \"team\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void analyticsTracksClicks() throws Exception {
        String response = mockMvc.perform(post("/api/shorten").contentType("application/json")
                        .content("{\"longUrl\": \"https://example.com/track\"}"))
                .andReturn().getResponse().getContentAsString();
        String code = response.split("\"code\":\"")[1].split("\"")[0];

        mockMvc.perform(get("/" + code));
        mockMvc.perform(get("/" + code));

        mockMvc.perform(get("/api/analytics/" + code))
                .andExpect(status().isOk());
    }

    @Test
    void analytics404ForUnknownCode() throws Exception {
        mockMvc.perform(get("/api/analytics/unknown1"))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteDeactivatesLink() throws Exception {
        String response = mockMvc.perform(post("/api/shorten").contentType("application/json")
                        .content("{\"longUrl\": \"https://example.com/del\"}"))
                .andReturn().getResponse().getContentAsString();
        String code = response.split("\"code\":\"")[1].split("\"")[0];

        mockMvc.perform(delete("/api/links/" + code))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/" + code))
                .andExpect(status().isNotFound());
    }

    private static void assertCodeLength(String code) {
        if (code.length() != 7) {
            throw new AssertionError("expected a 7-character generated code, got: " + code);
        }
    }
}
