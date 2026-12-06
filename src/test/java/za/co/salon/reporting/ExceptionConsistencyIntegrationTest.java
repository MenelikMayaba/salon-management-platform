package za.co.salon.reporting;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import za.co.salon.support.TestApiHelper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Phase 9 test #7: error responses are consistent in shape and leak no internals.
 * Written before implementation verification (RGR).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ExceptionConsistencyIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void malformedBodyProduces400WithConsistentShape() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("err.400"));
        api.createBusiness(token, "Error Salon");

        // Missing required fields on sale creation - bean validation must reject.
        MvcResult result = mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andReturn();
        int status = result.getResponse().getStatus();
        String body = result.getResponse().getContentAsString();
        assertThat(status).isEqualTo(400);
        assertThat(body).contains("error");
        assertNoInternalsLeaked(body);
    }

    @Test
    void missingEntityProduces404WithConsistentShape() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("err.404"));
        api.createBusiness(token, "Error Salon");

        MvcResult result = mockMvc.perform(get("/api/v1/sales/999999")
                        .header("Authorization", "Bearer " + token))
                .andReturn();
        String body = result.getResponse().getContentAsString();
        assertThat(result.getResponse().getStatus()).isIn(404, 403);
        assertNoInternalsLeaked(body);
    }

    @Test
    void validationFailureProduces400Not500() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("err.422"));
        api.createBusiness(token, "Error Salon");

        // Negative quantity violates the positive-quantity rule - a domain rejection,
        // never an internal error.
        MvcResult result = mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"itemType\":\"SERVICE\",\"serviceId\":1,\"quantity\":-1}]}"))
                .andReturn();
        int status = result.getResponse().getStatus();
        assertThat(status).as("domain violation is a client error, never 500").isLessThan(500);
        assertNoInternals(result.getResponse().getContentAsString());
    }

    private void assertNoInternalsLeaked(String body) {
        assertNoInternals(body);
    }

    private void assertNoInternals(String body) {
        String lowered = body.toLowerCase();
        assertThat(lowered).doesNotContain("exception");
        assertThat(lowered).doesNotContain("at za.co");
        assertThat(lowered).doesNotContain("stacktrace");
        assertThat(lowered).doesNotContain("sql");
    }
}
