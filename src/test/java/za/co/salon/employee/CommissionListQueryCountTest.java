package za.co.salon.employee;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.stat.Statistics;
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
 * N+1 regression guard for GET /employees/{id}/commissions (blueprint rule 15):
 * the SQL statement count must be identical for 1 commission and for several.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CommissionListQueryCountTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private EntityManager entityManager;

    @Test
    void queryCountDoesNotScaleWithCommissionCount() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("qc.commissions"));
        api.createBusiness(token, "Commission QC Salon");
        long employeeId = createEmployeeWithRule(token);
        long serviceId = createService(token);

        completeServiceSale(token, serviceId, employeeId);
        long countSmall = countStatementsDuringList(token, employeeId);

        for (int index = 0; index < 3; index++) {
            completeServiceSale(token, serviceId, employeeId);
        }
        long countLarge = countStatementsDuringList(token, employeeId);

        assertThat(countLarge)
                .as("SQL statement count must not grow with commission count (small=%d, large=%d)", countSmall, countLarge)
                .isEqualTo(countSmall);
    }

    private long countStatementsDuringList(String token, long employeeId) throws Exception {
        entityManager.flush();
        entityManager.clear();
        Statistics statistics = entityManagerFactory.unwrap(org.hibernate.SessionFactory.class).getStatistics();
        long before = statistics.getPrepareStatementCount();
        mockMvc.perform(get("/api/v1/employees/" + employeeId + "/commissions")
                .header("Authorization", "Bearer " + token));
        return statistics.getPrepareStatementCount() - before;
    }

    private long createEmployeeWithRule(String token) throws Exception {
        MvcResult employee = mockMvc.perform(post("/api/v1/employees")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Thandi\",\"lastName\":\"Zulu\""
                                + ",\"employmentStatus\":\"ACTIVE\",\"employmentStartDate\":\"2025-01-15\"}"))
                .andReturn();
        long employeeId = extractId(employee.getResponse().getContentAsString());
        mockMvc.perform(post("/api/v1/employees/" + employeeId + "/commission-rules")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"percentageRate\":0.2000,\"effectiveFrom\":\"2020-01-01\"}"))
                .andReturn();
        return employeeId;
    }

    private long createService(String token) throws Exception {
        MvcResult category = mockMvc.perform(post("/api/v1/service-categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Hair\"}"))
                .andReturn();
        long categoryId = extractId(category.getResponse().getContentAsString());
        MvcResult service = mockMvc.perform(post("/api/v1/services")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":" + categoryId + ",\"name\":\"Cut\""
                                + ",\"durationMinutes\":30,\"price\":500.0000}"))
                .andReturn();
        return extractId(service.getResponse().getContentAsString());
    }

    private long completeServiceSale(String token, long serviceId, long employeeId) throws Exception {
        MvcResult sale = mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"itemType\":\"SERVICE\",\"serviceId\":" + serviceId
                                + ",\"quantity\":1,\"employeeId\":" + employeeId + "}]}"))
                .andReturn();
        long saleId = extractId(sale.getResponse().getContentAsString());
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/payments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"CASH\",\"amount\":500.0000"
                                + ",\"idempotencyKey\":\"p" + saleId + "\"}"))
                .andReturn();
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/complete")
                        .header("Authorization", "Bearer " + token))
                .andReturn();
        return saleId;
    }

    private long extractId(String json) {
        int index = json.indexOf("\"id\":");
        int start = index + 5;
        int end = start;
        while (end < json.length() && Character.isDigit(json.charAt(end))) {
            end++;
        }
        return Long.parseLong(json.substring(start, end));
    }
}
