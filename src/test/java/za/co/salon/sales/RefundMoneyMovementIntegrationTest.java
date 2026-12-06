package za.co.salon.sales;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import za.co.salon.finance.entity.Account;
import za.co.salon.finance.entity.JournalEntry;
import za.co.salon.finance.entity.JournalEntryLine;
import za.co.salon.finance.repository.AccountRepository;
import za.co.salon.finance.repository.JournalEntryLineRepository;
import za.co.salon.finance.repository.JournalEntryRepository;
import za.co.salon.inventory.entity.ProductStockBalance;
import za.co.salon.inventory.entity.InventoryMovement;
import za.co.salon.inventory.repository.InventoryMovementRepository;
import za.co.salon.inventory.repository.ProductStockBalanceRepository;
import za.co.salon.support.TestApiHelper;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 9 slices A2 and A3: refunds carry a payment method and post the cash/bank
 * outflow (closing the phase-5 ledger gap), and the restock flag drives product
 * items back into inventory with a CUSTOMER_RETURN movement plus COGS reversal.
 * Written before implementation (RGR).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RefundMoneyMovementIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductStockBalanceRepository balanceRepository;

    @Autowired
    private InventoryMovementRepository movementRepository;

    @Autowired
    private JournalEntryRepository entryRepository;

    @Autowired
    private JournalEntryLineRepository lineRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Test
    void fullRefundPostsCashOutflow() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("refund.money"));
        long businessId = api.createBusiness(token, "Refund Money Salon");
        long saleId = seedAndCompleteSale(token, businessId);

        MvcResult refundResult = mockMvc.perform(post("/api/v1/sales/" + saleId + "/refunds")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":400.0000,\"reason\":\"unhappy\",\"paymentMethod\":\"CASH\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        long refundId = extractId(refundResult.getResponse().getContentAsString());

        // The money-movement half the ledger always missed: DR 1100 / CR 1000 for cash.
        JournalEntry outflow = entryRepository
                .findByBusinessIdAndSourceTypeAndSourceId(businessId, "REFUND_PAYMENT", refundId)
                .orElseThrow(() -> new AssertionError("missing refund outflow entry"));
        assertLines(outflow, new String[][]{{"1100", "400.0000", "0"}, {"1000", "0", "400.0000"}});
    }

    @Test
    void restockFlagReturnsProductsToInventoryAndReversesCogs() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("refund.restock"));
        long businessId = api.createBusiness(token, "Restock Salon");
        long productId = createProduct(token, "Shampoo", "150.0000");
        seedStock(businessId, productId, "10", "60.0000");
        long saleId = seedAndCompleteSale(token, businessId);

        // Stock was 10, sale took 1 -> 9. Full refund WITH restock -> back to 10.
        MvcResult refundResult = mockMvc.perform(post("/api/v1/sales/" + saleId + "/refunds")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":400.0000,\"reason\":\"unhappy\",\"paymentMethod\":\"EFT\",\"restock\":true}"))
                .andExpect(status().isCreated())
                .andReturn();
        long refundId = extractId(refundResult.getResponse().getContentAsString());

        ProductStockBalance balance = balanceRepository.findByBusinessIdAndProductId(businessId, productId).orElseThrow();
        assertThat(balance.getQuantityOnHand().compareTo(new BigDecimal("10.0000"))).isZero();

        // CUSTOMER_RETURN movement at the original COGS value.
        List<InventoryMovement> returns = movementRepository.findAllByReferenceTypeAndReferenceId("CUSTOMER_RETURN", saleId);
        assertThat(returns).hasSize(1);
        assertThat(returns.get(0).getQuantityChange().compareTo(new BigDecimal("1.0000"))).isZero();
        assertThat(returns.get(0).getUnitCost().compareTo(new BigDecimal("60.0000"))).isZero();

        // COGS reverses: DR 1200 / CR 5000 at the original cost.
        JournalEntry cogsReversal = entryRepository
                .findByBusinessIdAndSourceTypeAndSourceId(businessId, "REFUND_COGS_REVERSAL", refundId)
                .orElseThrow(() -> new AssertionError("missing COGS reversal entry"));
        assertLines(cogsReversal, new String[][]{{"1200", "60.0000", "0"}, {"5000", "0", "60.0000"}});
    }

    @Test
    void withoutRestockFlagInventoryStaysDeducted() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("refund.nostock"));
        long businessId = api.createBusiness(token, "No Restock Salon");
        long productId = createProduct(token, "Shampoo", "150.0000");
        seedStock(businessId, productId, "10", "60.0000");
        long saleId = seedAndCompleteSale(token, businessId);

        mockMvc.perform(post("/api/v1/sales/" + saleId + "/refunds")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":400.0000,\"reason\":\"unhappy\",\"paymentMethod\":\"EFT\"}"))
                .andExpect(status().isCreated());

        // Default false: stock stays at 9, no return movement, no COGS reversal.
        ProductStockBalance balance = balanceRepository.findByBusinessIdAndProductId(businessId, productId).orElseThrow();
        assertThat(balance.getQuantityOnHand().compareTo(new BigDecimal("9.0000"))).isZero();
        assertThat(movementRepository.findAllByReferenceTypeAndReferenceId("CUSTOMER_RETURN", saleId)).isEmpty();
        assertThat(entryRepository.findAll().stream()
                .filter(e -> "REFUND_COGS_REVERSAL".equals(e.getSourceType()))
                .count()).isZero();
    }

    private void assertLines(JournalEntry entry, String[][] expected) {
        List<JournalEntryLine> lines = lineRepository.findAllByJournalEntryId(entry.getId());
        assertThat(lines).as(entry.getSourceType() + " line count").hasSize(expected.length);
        Map<String, BigDecimal[]> byCode = new HashMap<>();
        for (JournalEntryLine line : lines) {
            Account account = accountRepository.findById(line.getAccountId()).orElseThrow();
            byCode.put(account.getAccountCode(), new BigDecimal[]{line.getDebit(), line.getCredit()});
        }
        for (String[] expectation : expected) {
            BigDecimal[] amounts = byCode.get(expectation[0]);
            assertThat(amounts).as("line for account " + expectation[0]).isNotNull();
            assertThat(amounts[0].compareTo(new BigDecimal(expectation[1]))).as("debit on " + expectation[0]).isZero();
            assertThat(amounts[1].compareTo(new BigDecimal(expectation[2]))).as("credit on " + expectation[0]).isZero();
        }
    }

    private long seedAndCompleteSale(String token, long businessId) throws Exception {
        long serviceId = createService(token, "Haircut", "250.0000");
        long productId = 0;
        List<za.co.salon.inventory.entity.ProductStockBalance> existing = balanceRepository.findAllByBusinessId(businessId);
        for (za.co.salon.inventory.entity.ProductStockBalance b : existing) {
            productId = b.getProductId();
        }
        if (productId == 0) {
            productId = createProduct(token, "Shampoo", "150.0000");
            seedStock(businessId, productId, "10", "60.0000");
        }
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
                                + ",\"idempotencyKey\":\"rm-p" + saleId + "\"}"))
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
