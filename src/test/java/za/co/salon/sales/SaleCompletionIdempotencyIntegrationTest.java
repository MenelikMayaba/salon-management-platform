package za.co.salon.sales;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import za.co.salon.employee.repository.CommissionRepository;
import za.co.salon.sales.entity.SaleItem;
import za.co.salon.sales.repository.SaleItemRepository;
import za.co.salon.support.TestApiHelper;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Same-sale completion must be idempotent. A repeated or concurrent request is
 * the same logical operation, not permission to duplicate stock, commission,
 * and accounting effects. Not transactional because the concurrency test needs
 * real committing transactions.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SaleCompletionIdempotencyIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SaleItemRepository saleItemRepository;

    @Autowired
    private CommissionRepository commissionRepository;

    @Test
    void repeatedCompletionReturnsExistingCompletedSaleWithoutDuplicatingCommission() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("complete.repeat"));
        api.createBusiness(token, "Repeat Completion Salon");
        long employeeId = createEmployeeWithRule(token);
        long serviceId = createService(token);
        long saleId = createPaidServiceSale(token, serviceId, employeeId);

        MvcResult first = mockMvc.perform(post("/api/v1/sales/" + saleId + "/complete")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        MvcResult second = mockMvc.perform(post("/api/v1/sales/" + saleId + "/complete")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode firstBody = new ObjectMapper().readTree(first.getResponse().getContentAsString());
        JsonNode secondBody = new ObjectMapper().readTree(second.getResponse().getContentAsString());
        assertThat(secondBody.get("saleNumber").asText()).isEqualTo(firstBody.get("saleNumber").asText());
        assertThat(secondBody.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(commissionCountForSale(saleId)).isEqualTo(1);
    }

    @Test
    void concurrentCompletionOfSameSaleProducesOneSetOfCompletionEffects() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("complete.same.race"));
        api.createBusiness(token, "Same Sale Race Salon");
        long employeeId = createEmployeeWithRule(token);
        long serviceId = createService(token);
        long saleId = createPaidServiceSale(token, serviceId, employeeId);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try {
            Future<Integer> first = pool.submit(() -> complete(token, saleId, ready, go));
            Future<Integer> second = pool.submit(() -> complete(token, saleId, ready, go));
            ready.await();
            go.countDown();
            assertThat(first.get()).isEqualTo(200);
            assertThat(second.get()).isEqualTo(200);
        } finally {
            pool.shutdownNow();
        }

        MvcResult detail = mockMvc.perform(get("/api/v1/sales/" + saleId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = new ObjectMapper().readTree(detail.getResponse().getContentAsString());
        assertThat(body.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(commissionCountForSale(saleId)).isEqualTo(1);
    }

    private int complete(String token, long saleId, CountDownLatch ready, CountDownLatch go) {
        try {
            ready.countDown();
            go.await();
            return mockMvc.perform(post("/api/v1/sales/" + saleId + "/complete")
                            .header("Authorization", "Bearer " + token))
                    .andReturn().getResponse().getStatus();
        } catch (Exception exception) {
            throw new RuntimeException(exception);
        }
    }

    private int commissionCountForSale(long saleId) {
        List<SaleItem> items = saleItemRepository.findAllBySaleId(saleId);
        int count = 0;
        for (SaleItem item : items) {
            count += commissionRepository.findAllBySaleItemId(item.getId()).size();
        }
        return count;
    }

    private long createEmployeeWithRule(String token) throws Exception {
        MvcResult employee = mockMvc.perform(post("/api/v1/employees")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Thandi\",\"lastName\":\"Zulu\",\"employmentStatus\":\"ACTIVE\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        long employeeId = extractId(employee.getResponse().getContentAsString());
        mockMvc.perform(post("/api/v1/employees/" + employeeId + "/commission-rules")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"percentageRate\":0.2000,\"effectiveFrom\":\"2020-01-01\"}"))
                .andExpect(status().isCreated());
        return employeeId;
    }

    private long createService(String token) throws Exception {
        MvcResult category = mockMvc.perform(post("/api/v1/service-categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Hair\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        long categoryId = extractId(category.getResponse().getContentAsString());
        MvcResult service = mockMvc.perform(post("/api/v1/services")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":" + categoryId + ",\"name\":\"Cut\""
                                + ",\"durationMinutes\":30,\"price\":500.0000}"))
                .andExpect(status().isCreated())
                .andReturn();
        return extractId(service.getResponse().getContentAsString());
    }

    private long createPaidServiceSale(String token, long serviceId, long employeeId) throws Exception {
        MvcResult sale = mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"itemType\":\"SERVICE\",\"serviceId\":" + serviceId
                                + ",\"quantity\":1,\"employeeId\":" + employeeId + "}]}"))
                .andExpect(status().isCreated())
                .andReturn();
        long saleId = extractId(sale.getResponse().getContentAsString());
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/payments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"CASH\",\"amount\":500.0000"
                                + ",\"idempotencyKey\":\"complete-test-" + saleId + "\"}"))
                .andExpect(status().isCreated());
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
