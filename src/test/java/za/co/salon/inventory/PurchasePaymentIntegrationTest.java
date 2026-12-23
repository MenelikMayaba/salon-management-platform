package za.co.salon.inventory;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import za.co.salon.finance.entity.JournalEntry;
import za.co.salon.finance.repository.JournalEntryRepository;
import za.co.salon.inventory.entity.Purchase;
import za.co.salon.inventory.entity.PurchasePayment;
import za.co.salon.inventory.repository.PurchasePaymentRepository;
import za.co.salon.inventory.repository.PurchaseRepository;
import za.co.salon.support.TestApiHelper;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Purchase payments must be retry-safe and every partial payment must post its own ledger entry. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PurchasePaymentIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PurchasePaymentRepository paymentRepository;

    @Autowired
    private PurchaseRepository purchaseRepository;

    @Autowired
    private JournalEntryRepository journalEntryRepository;

    @Test
    void missingIdempotencyKeyIsRejected() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("purchase.pay.missingkey"));
        api.createBusiness(token, "Missing Key Salon");
        long purchaseId = receivedPurchase(token, "100.0000");

        MvcResult result = mockMvc.perform(post("/api/v1/purchases/" + purchaseId + "/pay")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":40.0000,\"paymentMethod\":\"EFT\"}"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
    }

    @Test
    void replayedIdempotencyKeyReturnsSamePaymentWithoutDuplicating() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("purchase.pay.replay"));
        long businessId = api.createBusiness(token, "Purchase Replay Salon");
        long purchaseId = receivedPurchase(token, "100.0000");
        String body = paymentBody("40.0000", "EFT", "replay-key-1", "supplier-ref-1");

        MvcResult first = mockMvc.perform(post("/api/v1/purchases/" + purchaseId + "/pay")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn();
        long firstPaymentId = extractId(first.getResponse().getContentAsString());

        MvcResult replay = mockMvc.perform(post("/api/v1/purchases/" + purchaseId + "/pay")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(extractId(replay.getResponse().getContentAsString())).isEqualTo(firstPaymentId);

        List<PurchasePayment> payments = paymentRepository.findAllByPurchaseIdOrderByReceivedAtAsc(purchaseId);
        assertThat(payments).as("replayed key must not create a second payment row").hasSize(1);
        Purchase purchase = purchaseRepository.findById(purchaseId).orElseThrow();
        assertThat(purchase.getAmountPaid().compareTo(new BigDecimal("40.0000"))).isZero();
        assertThat(journalEntryRepository
                .findByBusinessIdAndSourceTypeAndSourceId(businessId, "PURCHASE_PAYMENT", firstPaymentId))
                .as("the original payment must have exactly one addressable journal entry")
                .isPresent();
    }

    @Test
    void conflictingIdempotencyKeyIsRejectedWithoutChangingPaymentState() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("purchase.pay.conflict"));
        api.createBusiness(token, "Payment Conflict Salon");
        long purchaseId = receivedPurchase(token, "100.0000");

        mockMvc.perform(post("/api/v1/purchases/" + purchaseId + "/pay")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentBody("40.0000", "EFT", "conflict-key", "ref-a")))
                .andExpect(status().isOk());

        MvcResult conflict = mockMvc.perform(post("/api/v1/purchases/" + purchaseId + "/pay")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentBody("50.0000", "EFT", "conflict-key", "ref-a")))
                .andReturn();
        assertThat(conflict.getResponse().getStatus()).isEqualTo(409);
        assertThat(paymentRepository.findAllByPurchaseIdOrderByReceivedAtAsc(purchaseId)).hasSize(1);
        Purchase purchase = purchaseRepository.findById(purchaseId).orElseThrow();
        assertThat(purchase.getAmountPaid().compareTo(new BigDecimal("40.0000"))).isZero();
    }

    @Test
    void partialPaymentsPostSeparateJournalEntriesAndExposePaymentHistory() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("purchase.pay.partial"));
        long businessId = api.createBusiness(token, "Partial Payment Salon");
        long purchaseId = receivedPurchase(token, "100.0000");

        MvcResult first = mockMvc.perform(post("/api/v1/purchases/" + purchaseId + "/pay")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentBody("40.0000", "EFT", "partial-1", "ref-1")))
                .andExpect(status().isOk())
                .andReturn();
        MvcResult second = mockMvc.perform(post("/api/v1/purchases/" + purchaseId + "/pay")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentBody("60.0000", "CASH", "partial-2", "ref-2")))
                .andExpect(status().isOk())
                .andReturn();
        long firstPaymentId = extractId(first.getResponse().getContentAsString());
        long secondPaymentId = extractId(second.getResponse().getContentAsString());
        assertThat(secondPaymentId).isNotEqualTo(firstPaymentId);

        JournalEntry firstEntry = journalEntryRepository
                .findByBusinessIdAndSourceTypeAndSourceId(businessId, "PURCHASE_PAYMENT", firstPaymentId)
                .orElseThrow(() -> new AssertionError("missing first partial-payment journal"));
        JournalEntry secondEntry = journalEntryRepository
                .findByBusinessIdAndSourceTypeAndSourceId(businessId, "PURCHASE_PAYMENT", secondPaymentId)
                .orElseThrow(() -> new AssertionError("missing second partial-payment journal"));
        assertThat(secondEntry.getId()).isNotEqualTo(firstEntry.getId());

        MvcResult detail = mockMvc.perform(get("/api/v1/purchases/" + purchaseId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        String json = detail.getResponse().getContentAsString();
        assertThat(json).contains("\"status\":\"PAID\"");
        assertThat(json).contains("\"amountPaid\":100.0000");
        assertThat(json).contains("\"payments\":[");
        assertThat(json).contains("partial-1");
        assertThat(json).contains("partial-2");
    }

    @Test
    void invalidPaymentMethodIsRejected() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("purchase.pay.badmethod"));
        api.createBusiness(token, "Bad Method Salon");
        long purchaseId = receivedPurchase(token, "100.0000");

        MvcResult result = mockMvc.perform(post("/api/v1/purchases/" + purchaseId + "/pay")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentBody("40.0000", "MAGIC", "bad-method-key", null)))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(paymentRepository.findAllByPurchaseIdOrderByReceivedAtAsc(purchaseId)).isEmpty();
    }

    private long receivedPurchase(String token, String totalAmount) throws Exception {
        long supplierId = createSupplier(token);
        long productId = createProduct(token);
        BigDecimal quantity = new BigDecimal("2.0000");
        BigDecimal unitCost = new BigDecimal(totalAmount).divide(quantity);
        MvcResult purchase = mockMvc.perform(post("/api/v1/purchases")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"supplierId\":" + supplierId + ",\"purchaseDate\":\"2026-12-15\""
                                + ",\"items\":[{\"productId\":" + productId + ",\"quantity\":2,\"unitCost\":"
                                + unitCost + "}]}"))
                .andExpect(status().isCreated())
                .andReturn();
        long purchaseId = extractId(purchase.getResponse().getContentAsString());
        mockMvc.perform(post("/api/v1/purchases/" + purchaseId + "/receive")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        return purchaseId;
    }

    private String paymentBody(String amount, String method, String key, String reference) {
        String referenceJson = reference == null ? "" : ",\"referenceNumber\":\"" + reference + "\"";
        return "{\"amount\":" + amount + ",\"paymentMethod\":\"" + method + "\""
                + ",\"idempotencyKey\":\"" + key + "\"" + referenceJson + "}";
    }

    private long createSupplier(String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"BeautyWholesale\"}"))
                .andExpect(status().isCreated()).andReturn();
        return extractId(result.getResponse().getContentAsString());
    }

    private long createProduct(String token) throws Exception {
        MvcResult category = mockMvc.perform(post("/api/v1/product-categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Retail\"}"))
                .andReturn();
        long categoryId = extractId(category.getResponse().getContentAsString());
        MvcResult product = mockMvc.perform(post("/api/v1/products")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":" + categoryId + ",\"name\":\"Shampoo\",\"sellingPrice\":150}"))
                .andExpect(status().isCreated()).andReturn();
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
