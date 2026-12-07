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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import za.co.salon.support.TestApiHelper;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Read-model tests for the sale list/detail contract. Written before implementation
 * (RGR): the UI must be able to reload a sale and see payment/refund truth instead
 * of depending on component memory.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SaleReadModelIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void detailExposesSummaryAndPaymentHistory() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("read.detail"));
        api.createBusiness(token, "Read Model Salon");
        long serviceId = createService(token, "Detail Cut", "100.0000");
        long saleId = createServiceSale(token, serviceId, "100.0000");

        addPayment(token, saleId, "CASH", "40.0000", "50.0000", "detail-key-1")
                .andExpect(status().isCreated());
        addPayment(token, saleId, "CARD", "20.0000", null, "detail-key-2")
                .andExpect(status().isCreated());

        JsonNode detail = getSale(token, saleId);
        assertThat(detail.hasNonNull("createdAt")).isTrue();
        assertThat(money(detail, "paidAmount")).isEqualByComparingTo("60.0000");
        assertThat(money(detail, "refundedAmount")).isEqualByComparingTo("0");
        assertThat(money(detail, "outstandingAmount")).isEqualByComparingTo("40.0000");
        assertThat(detail.get("payments").isArray()).isTrue();
        assertThat(detail.get("payments")).hasSize(2);
        assertThat(money(detail.get("payments").get(1), "amount")).isEqualByComparingTo("20.0000");
        JsonNode payment = detail.get("payments").get(0);
        assertThat(payment.get("paymentMethod").asText()).isEqualTo("CASH");
        assertThat(money(payment, "amount")).isEqualByComparingTo("40.0000");
        assertThat(money(payment, "amountTendered")).isEqualByComparingTo("50.0000");
        assertThat(money(payment, "changeAmount")).isEqualByComparingTo("10.0000");
        assertThat(detail.get("refunds").isArray()).isTrue();
        assertThat(detail.get("refunds")).isEmpty();
    }

    @Test
    void listExposesBatchSummariesWithoutDetailCollections() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("read.list"));
        api.createBusiness(token, "List Read Salon");
        long serviceId = createService(token, "List Cut", "100.0000");
        long firstSaleId = createServiceSale(token, serviceId, "100.0000");
        long secondSaleId = createServiceSale(token, serviceId, "100.0000");
        addPayment(token, firstSaleId, "CASH", "25.0000", "25.0000", "list-key-1")
                .andExpect(status().isCreated());
        addPayment(token, secondSaleId, "CARD", "50.0000", null, "list-key-2")
                .andExpect(status().isCreated());

        MvcResult result = mockMvc.perform(get("/api/v1/sales?page=0&size=10")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode content = objectMapper.readTree(result.getResponse().getContentAsString()).get("content");
        JsonNode first = findSale(content, firstSaleId);
        JsonNode second = findSale(content, secondSaleId);

        assertThat(first.hasNonNull("createdAt")).isTrue();
        assertThat(money(first, "paidAmount")).isEqualByComparingTo("25.0000");
        assertThat(money(first, "outstandingAmount")).isEqualByComparingTo("75.0000");
        assertThat(money(second, "paidAmount")).isEqualByComparingTo("50.0000");
        assertThat(money(second, "outstandingAmount")).isEqualByComparingTo("50.0000");
        assertThat(isMissingOrNull(first, "payments")).isTrue();
        assertThat(isMissingOrNull(first, "refunds")).isTrue();
    }

    @Test
    void refundHistoryIsExposedAfterReload() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("read.refund"));
        api.createBusiness(token, "Refund Read Salon");
        long serviceId = createService(token, "Refund Cut", "100.0000");
        long saleId = createServiceSale(token, serviceId, "100.0000");
        addPayment(token, saleId, "CASH", "100.0000", "100.0000", "refund-read-pay")
                .andExpect(status().isCreated());
        completeSale(token, saleId);

        mockMvc.perform(post("/api/v1/sales/" + saleId + "/refunds")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":40.0000,\"paymentMethod\":\"CASH\",\"reason\":\"Client correction\"}"))
                .andExpect(status().isCreated());

        JsonNode detail = getSale(token, saleId);
        assertThat(money(detail, "refundedAmount")).isEqualByComparingTo("40.0000");
        assertThat(detail.get("refunds").isArray()).isTrue();
        assertThat(detail.get("refunds")).hasSize(1);
        JsonNode refund = detail.get("refunds").get(0);
        assertThat(money(refund, "amount")).isEqualByComparingTo("40.0000");
        assertThat(refund.get("paymentMethod").asText()).isEqualTo("CASH");
        assertThat(refund.get("reason").asText()).isEqualTo("Client correction");
        assertThat(refund.hasNonNull("refundedAt")).isTrue();
    }

    @Test
    void refundCannotExceedSuccessfulPaymentsReceived() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("refund.received"));
        api.createBusiness(token, "Refund Guard Salon");
        long serviceId = createService(token, "Guard Cut", "100.0000");
        long saleId = createServiceSale(token, serviceId, "100.0000");
        addPayment(token, saleId, "CASH", "40.0000", "40.0000", "guard-pay")
                .andExpect(status().isCreated());
        completeSale(token, saleId);

        MvcResult result = mockMvc.perform(post("/api/v1/sales/" + saleId + "/refunds")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":40.0001,\"paymentMethod\":\"CASH\",\"reason\":\"Too much\"}"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(422);
    }

    @Test
    void partiallyPaidSaleCannotProduceCashRefundWhileOutstanding() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("refund.partialpaid"));
        api.createBusiness(token, "Partially Paid Refund Salon");
        long serviceId = createService(token, "Partial Cut", "100.0000");
        long saleId = createServiceSale(token, serviceId, "100.0000");
        addPayment(token, saleId, "CASH", "40.0000", "40.0000", "partial-paid-key")
                .andExpect(status().isCreated());
        completeSale(token, saleId);

        MvcResult result = mockMvc.perform(post("/api/v1/sales/" + saleId + "/refunds")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":40.0000,\"paymentMethod\":\"CASH\",\"reason\":\"Underpaid sale\"}"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(422);
    }

    @Test
    void unpaidSaleCannotProduceCashRefund() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("refund.unpaid"));
        api.createBusiness(token, "Unpaid Refund Salon");
        long serviceId = createService(token, "Unpaid Cut", "100.0000");
        long saleId = createServiceSale(token, serviceId, "100.0000");
        completeSale(token, saleId);

        MvcResult result = mockMvc.perform(post("/api/v1/sales/" + saleId + "/refunds")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":1.0000,\"paymentMethod\":\"CASH\",\"reason\":\"Not received\"}"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(422);
    }

    @Test
    void cashChangeIsComputedByServer() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("change.cash"));
        api.createBusiness(token, "Change Salon");
        long serviceId = createService(token, "Change Cut", "100.0000");
        long saleId = createServiceSale(token, serviceId, "100.0000");

        MvcResult result = addPayment(token, saleId, "CASH", "80.0000", "100.0000", "change-key-1")
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode payment = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(money(payment, "amount")).isEqualByComparingTo("80.0000");
        assertThat(money(payment, "amountTendered")).isEqualByComparingTo("100.0000");
        assertThat(money(payment, "changeAmount")).isEqualByComparingTo("20.0000");
    }

    @Test
    void saleReadModelDoesNotExposeAnotherTenantsSale() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String firstToken = api.registerUser(TestApiHelper.uniqueEmail("tenant.first"));
        api.createBusiness(firstToken, "First Tenant Salon");
        long serviceId = createService(firstToken, "Tenant Cut", "100.0000");
        long saleId = createServiceSale(firstToken, serviceId, "100.0000");
        addPayment(firstToken, saleId, "CASH", "40.0000", "40.0000", "tenant-key-1")
                .andExpect(status().isCreated());

        String secondToken = api.registerUser(TestApiHelper.uniqueEmail("tenant.second"));
        api.createBusiness(secondToken, "Second Tenant Salon");

        MvcResult detailResult = mockMvc.perform(get("/api/v1/sales/" + saleId)
                        .header("Authorization", "Bearer " + secondToken))
                .andReturn();
        assertThat(detailResult.getResponse().getStatus()).isEqualTo(404);

        MvcResult listResult = mockMvc.perform(get("/api/v1/sales?page=0&size=20")
                        .header("Authorization", "Bearer " + secondToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode content = objectMapper.readTree(listResult.getResponse().getContentAsString()).get("content");
        for (JsonNode sale : content) {
            assertThat(sale.get("id").asLong()).isNotEqualTo(saleId);
        }
    }

    @Test
    void invalidTenderedAmountsAreRejected() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("change.invalid"));
        api.createBusiness(token, "Invalid Change Salon");
        long serviceId = createService(token, "Invalid Cut", "100.0000");
        long saleId = createServiceSale(token, serviceId, "100.0000");

        MvcResult cashUnderTendered = addPayment(token, saleId, "CASH", "80.0000", "70.0000", "under-key")
                .andReturn();
        assertThat(cashUnderTendered.getResponse().getStatus()).isEqualTo(422);

        MvcResult cardOverTendered = addPayment(token, saleId, "CARD", "80.0000", "100.0000", "card-key")
                .andReturn();
        assertThat(cardOverTendered.getResponse().getStatus()).isEqualTo(422);
    }

    private long createService(String token, String name, String price) throws Exception {
        MvcResult category = mockMvc.perform(post("/api/v1/service-categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hair\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        long categoryId = objectMapper.readTree(category.getResponse().getContentAsString()).get("id").asLong();
        MvcResult service = mockMvc.perform(post("/api/v1/services")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":" + categoryId + ",\"name\":\"" + name
                                + "\",\"durationMinutes\":30,\"price\":" + price + "}"))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(service.getResponse().getContentAsString()).get("id").asLong();
    }

    private long createServiceSale(String token, long serviceId, String expectedTotal) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"itemType\":\"SERVICE\",\"serviceId\":" + serviceId
                                + ",\"quantity\":1}]}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode sale = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(money(sale, "totalAmount")).isEqualByComparingTo(expectedTotal);
        return sale.get("id").asLong();
    }

    private ResultActions addPayment(String token, long saleId, String method, String amount,
                                     String amountTendered, String idempotencyKey) throws Exception {
        String tenderedJson = amountTendered == null ? "" : ",\"amountTendered\":" + amountTendered;
        return mockMvc.perform(post("/api/v1/sales/" + saleId + "/payments")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentMethod\":\"" + method + "\",\"amount\":" + amount
                        + tenderedJson + ",\"idempotencyKey\":\"" + idempotencyKey + "\"}"));
    }

    private void completeSale(String token, long saleId) throws Exception {
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/complete")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    private JsonNode getSale(String token, long saleId) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/sales/" + saleId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode findSale(JsonNode content, long saleId) {
        for (JsonNode sale : content) {
            if (sale.get("id").asLong() == saleId) {
                return sale;
            }
        }
        throw new AssertionError("Sale " + saleId + " not found in list response");
    }

    private BigDecimal money(JsonNode node, String field) {
        return new BigDecimal(node.get(field).asText());
    }

    private boolean isMissingOrNull(JsonNode node, String field) {
        return !node.has(field) || node.get(field).isNull();
    }
}
