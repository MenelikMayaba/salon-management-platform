package za.co.salon.audit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import za.co.salon.inventory.entity.ProductStockBalance;
import za.co.salon.inventory.repository.ProductStockBalanceRepository;
import za.co.salon.support.TestApiHelper;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 9 test #1: sensitive actions write audit rows with action, entity id,
 * new-values JSON and IP - and no secret material ever appears in any audit row.
 * Written before implementation (RGR).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuditCaptureIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductStockBalanceRepository balanceRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void saleCompletionWritesAuditRowWithEntityAndValues() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("audit.sale"));
        long businessId = api.createBusiness(token, "Audit Salon");
        long saleId = seedAndCompleteSale(token, businessId);

        List<?> rows = entityManager.createNativeQuery(
                        "SELECT action, entity_type, entity_id, new_values, ip_address, user_id"
                                + " FROM audit_logs WHERE business_id = :businessId AND action = 'SALE_COMPLETED'")
                .setParameter("businessId", businessId)
                .getResultList();
        assertThat(rows).as("one completion audit row").hasSize(1);
        Object[] row = (Object[]) rows.get(0);
        assertThat(row[1]).isEqualTo("SALE");
        assertThat(((Number) row[2]).longValue()).isEqualTo(saleId);
        assertThat(row[3]).as("new_values JSON present").isNotNull();
        assertThat(row[3].toString()).contains("400");
        assertThat(row[4]).as("ip address captured").isNotNull();
        assertThat(row[5]).as("user id captured").isNotNull();
    }

    @Test
    void refundWritesAuditRow() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("audit.refund"));
        long businessId = api.createBusiness(token, "Audit Refund Salon");
        long saleId = seedAndCompleteSale(token, businessId);

        mockMvc.perform(post("/api/v1/sales/" + saleId + "/refunds")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":400.0000,\"reason\":\"unhappy\",\"paymentMethod\":\"CASH\"}"))
                .andExpect(status().isCreated());

        List<?> rows = entityManager.createNativeQuery(
                        "SELECT action, entity_type, entity_id FROM audit_logs"
                                + " WHERE business_id = :businessId AND action = 'REFUND_ISSUED'")
                .setParameter("businessId", businessId)
                .getResultList();
        assertThat(rows).hasSize(1);
        assertThat(((Object[]) rows.get(0))[1]).isEqualTo("REFUND");
    }

    @Test
    void noSecretsAppearInAnyAuditRow() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("audit.secrets"));
        long businessId = api.createBusiness(token, "Audit Secrets Salon");
        seedAndCompleteSale(token, businessId);

        List<?> rows = entityManager.createNativeQuery(
                        "SELECT new_values, old_values FROM audit_logs WHERE business_id = :businessId")
                .setParameter("businessId", businessId)
                .getResultList();
        assertThat(rows).isNotEmpty();
        for (Object row : rows) {
            Object[] pair = (Object[]) row;
            String combined = (pair[0] == null ? "" : pair[0].toString())
                    + (pair[1] == null ? "" : pair[1].toString());
            String lowered = combined.toLowerCase();
            assertThat(lowered).doesNotContain("password");
            assertThat(lowered).doesNotContain("token");
            assertThat(lowered).doesNotContain("secret");
            assertThat(lowered).doesNotContain("bearer");
        }
    }

    private long seedAndCompleteSale(String token, long businessId) throws Exception {
        long serviceId = createService(token, "Haircut", "250.0000");
        long productId = createProduct(token, "Shampoo", "150.0000");
        seedStock(businessId, productId, "10", "60.0000");
        MvcResult sale = mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"itemType\":\"SERVICE\",\"serviceId\":" + serviceId + ",\"quantity\":1}"
                                + ",{\"itemType\":\"PRODUCT\",\"productId\":" + productId + ",\"quantity\":1}]}"))
                .andExpect(status().isCreated())
                .andReturn();
        long saleId = extractId(sale.getResponse().getContentAsString());
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/payments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"CASH\",\"amount\":400.0000"
                                + ",\"idempotencyKey\":\"audit-p" + saleId + "\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/complete")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        return saleId;
    }

    private void seedStock(long businessId, long productId, String quantity, String averageCost) {
        ProductStockBalance balance = balanceRepository
                .findByBusinessIdAndProductId(businessId, productId)
                .orElseGet(ProductStockBalance::new);
        balance.setBusinessId(businessId);
        balance.setProductId(productId);
        balance.setQuantityOnHand(new BigDecimal(quantity));
        balance.setAverageUnitCost(new BigDecimal(averageCost));
        balanceRepository.save(balance);
    }

    private long createService(String token, String name, String price) throws Exception {
        MvcResult category = mockMvc.perform(post("/api/v1/service-categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Hair\"}"))
                .andReturn();
        long categoryId = extractId(category.getResponse().getContentAsString());
        MvcResult service = mockMvc.perform(post("/api/v1/services")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":" + categoryId + ",\"name\":\"" + name
                                + "\",\"durationMinutes\":30,\"price\":" + price + "}"))
                .andReturn();
        return extractId(service.getResponse().getContentAsString());
    }

    private long createProduct(String token, String name, String price) throws Exception {
        MvcResult category = mockMvc.perform(post("/api/v1/product-categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Retail\"}"))
                .andReturn();
        long categoryId = extractId(category.getResponse().getContentAsString());
        MvcResult product = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":" + categoryId + ",\"name\":\"" + name
                                + "\",\"sellingPrice\":" + price + "}"))
                .andReturn();
        return extractId(product.getResponse().getContentAsString());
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
