package za.co.salon.reporting;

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

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 8 tests #7 and #8 plus role gates: empty businesses return zeros without
 * errors, tenant isolation holds on every report, and stylists are forbidden from
 * financial reports. Written before implementation (RGR).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ReportEdgeCasesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductStockBalanceRepository balanceRepository;

    @Test
    void emptyBusinessReturnsZerosEverywhere() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("report.empty"));
        api.createBusiness(token, "Empty Salon");

        LocalDate today = LocalDate.now();
        String pl = getReport(token, "/api/v1/reports/profit-loss", today);
        assertThat(pl).contains("\"totalRevenue\":0");
        assertThat(pl).contains("\"totalExpenses\":0");
        assertThat(pl).contains("\"netProfit\":0");

        String bs = mockMvc.perform(get("/api/v1/reports/balance-sheet")
                        .param("asOf", today.toString())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(bs).contains("\"totalAssets\":0");
        assertThat(bs).contains("\"totalEquity\":0");

        String cf = getReport(token, "/api/v1/reports/cash-flow", today);
        assertThat(cf).contains("\"totalInflow\":0");
        assertThat(cf).contains("\"netCashMovement\":0");

        String inv = mockMvc.perform(get("/api/v1/reports/inventory")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(inv).contains("\"totalValue\":0");
        assertThat(inv).contains("\"variance\":0");
    }

    @Test
    void tenantIsolationHidesOtherBusinessesData() throws Exception {
        // Business A: seeded with a real completed sale.
        TestApiHelper apiA = new TestApiHelper(mockMvc);
        String tokenA = apiA.registerUser(TestApiHelper.uniqueEmail("report.iso.a"));
        long businessA = apiA.createBusiness(tokenA, "Isolation Salon A");
        long serviceId = createService(tokenA);
        long productId = createProduct(tokenA);
        seedStock(businessA, productId, "10", "60.0000");
        long saleId = draftSale(tokenA, serviceId, productId);
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/complete")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk());

        // Business B: a different user's business, completely empty.
        TestApiHelper apiB = new TestApiHelper(mockMvc);
        String tokenB = apiB.registerUser(TestApiHelper.uniqueEmail("report.iso.b"));
        apiB.createBusiness(tokenB, "Isolation Salon B");

        LocalDate today = LocalDate.now();
        String plB = getReport(tokenB, "/api/v1/reports/profit-loss", today);
        assertThat(plB).contains("\"totalRevenue\":0");
        assertThat(plB).contains("\"netProfit\":0");

        // And A still sees its own numbers - the isolation is directional, not destructive.
        String plA = getReport(tokenA, "/api/v1/reports/profit-loss", today);
        assertThat(plA).contains("\"totalRevenue\":400.0000");
    }

    @Test
    void stylistIsForbiddenFromFinancialReports() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String ownerToken = api.registerUser(TestApiHelper.uniqueEmail("report.gate"));
        api.createBusiness(ownerToken, "Gate Salon");

        String stylistEmail = TestApiHelper.uniqueEmail("report.gate.stylist");
        api.registerUser(stylistEmail);
        api.addMember(ownerToken, stylistEmail, "STYLIST");
        String stylistToken = api.login(stylistEmail);

        LocalDate today = LocalDate.now();
        mockMvc.perform(get("/api/v1/reports/profit-loss")
                        .param("from", today.minusDays(1).toString())
                        .param("to", today.plusDays(1).toString())
                        .header("Authorization", "Bearer " + stylistToken))
                .andExpect(status().isForbidden());

        // But the operational sales report is open to any member, per the gate table.
        mockMvc.perform(get("/api/v1/reports/sales")
                        .param("from", today.minusDays(1).toString())
                        .param("to", today.plusDays(1).toString())
                        .header("Authorization", "Bearer " + stylistToken))
                .andExpect(status().isOk());
    }

    private String getReport(String token, String path, LocalDate today) throws Exception {
        return mockMvc.perform(get(path)
                        .param("from", today.minusDays(1).toString())
                        .param("to", today.plusDays(1).toString())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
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
                                + ",\"durationMinutes\":30,\"price\":250.0000}"))
                .andReturn();
        return extractId(service.getResponse().getContentAsString());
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
                        .content("{\"categoryId\":" + categoryId + ",\"name\":\"Shampoo\""
                                + ",\"sellingPrice\":150.0000}"))
                .andReturn();
        return extractId(product.getResponse().getContentAsString());
    }

    private long draftSale(String token, long serviceId, long productId) throws Exception {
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
                                + ",\"idempotencyKey\":\"iso-p" + saleId + "\"}"))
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
