package br.com.rfsoft.camelocare.appointment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OpenApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Test
    void exposesBusinessOperationsAndSchemas() throws Exception {
        byte[] content = mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        JsonNode document = mapper.readTree(content);
        assertThat(document.at("/info/version").asText()).isEqualTo("1.0.0");

        JsonNode paths = document.path("paths");
        int operations = 0;
        var names = paths.fieldNames();
        while (names.hasNext()) {
            String path = names.next();
            assertThat(path).startsWith("/api/v1/");
            for (String method : Set.of("get", "post", "put", "patch", "delete")) {
                if (paths.path(path).has(method)) {
                    operations++;
                }
            }
        }
        assertThat(operations).isEqualTo(9);

        JsonNode schemas = document.at("/components/schemas");
        for (String name : Set.of("AppointmentRequest", "AppointmentResponse", "CancelByCyclistRequest", "CancelByWorkshopRequest", "AppointmentAvailabilityResponse")) {
            assertThat(schemas.has(name)).as("schema %s", name).isTrue();
        }
        JsonNode responses = paths.path("/api/v1/appointments").path("post").path("responses");
        assertThat(responses.at("/201/headers/Location").isMissingNode()).isFalse();
        assertThat(responses.path("400").path("content").has("application/problem+json")).isTrue();

        JsonNode availability = paths.path("/api/v1/appointments/availability").path("get");
        assertThat(availability.path("parameters").size()).isEqualTo(2);
        availability.path("parameters").forEach(parameter ->
                assertThat(parameter.path("required").asBoolean()).isTrue());
        assertThat(availability.path("responses").has("503")).isTrue();
    }
}
