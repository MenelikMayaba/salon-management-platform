package za.co.salon.reporting;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import za.co.salon.finance.entity.Account;
import za.co.salon.finance.repository.AccountRepository;
import za.co.salon.inventory.entity.ProductStockBalance;
import za.co.salon.inventory.repository.ProductStockBalanceRepository;
import za.co.salon.support.TestApiHelper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 8 tests #4 and #5 plus the cash-flow report: date filtering is inclusive and
 * uses posting_date, reversed pairs net to zero in the P&amp;L, and cash movements
 * aggregate by source type. Written before implementation (RGR).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CashFlowAndFilteringIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductStockBalanceRepository balanceRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Test
    void cashFlowAggregatesMovementsBySourceType() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("report.cf"));
        long businessId = api.createBusiness(token, "Cash Flow Salon");
        seedWorkedExampleSale(token, businessId);
        postExpense(token, businessId, "5100", "2000.0000", "Rent for the month");

        LocalDate today = LocalDate.now();
        MvcResult result = mockMvc.perform(get("/api/v1/reports/cash-flow")
                        .param("from", today.minusDays(1).toString())
                        .param("to", today.plusDays(1).toString())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        String body = result.getResponse().getContentAsString();

        // Sale: 250 cash + 150 EFT in. Rent: 2000 out. Net -1600.
        assertThat(body).contains("SALE_PAYMENTS");
        assertThat(body).contains("EXPENSE");
        assertThat(body).contains("\"totalInflow\":400.0000");
        assertThat(body).contains("\"totalOutflow\":2000.0000");
        assertThat(body).contains("\"netCashMovement\":-1600.0000");
        // Honesty label: v1 is not a formal IAS-7 statement.
        assertThat(body).contains("not a formal IAS 7");
    }

    @Test
    void dateFilteringIsInclusiveOnPostingDate() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("report.df"));
        long businessId = api.createBusiness(token, "Date Filter Salon");
        seedWorkedExampleSale(token, businessId);

        LocalDate today = LocalDate.now();

        // Boundary-inclusive: exactly [today, today] contains today's postings.
        String inclusive = mockMvc.perform(get("/api/v1/reports/profit-loss")
                        .param("from", today.toString())
                        .param("to", today.toString())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(inclusive).contains("\"totalRevenue\":400.0000");

        // A range entirely in the past excludes today's postings.
        String past = mockMvc.perform(get("/api/v1/reports/profit-loss")
                        .param("from", today.minusDays(10).toString())
                        .param("to", today.minusDays(5).toString())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(past).contains("\"totalRevenue\":0");
        assertThat(past).contains("\"netProfit\":0");
    }

    @Test
    void reversedPairsNetToZeroInProfitAndLoss() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("report.rev"));
        long businessId = api.createBusiness(token, "Reversal Salon");
        long saleId = seedWorkedExampleSale(token, businessId);

        // Full refund reverses the recognition entry.
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/refunds")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":400.0000,\"reason\":\"Customer unhappy\",\"paymentMethod\":\"CASH\"}"))
                .andExpect(status().isCreated());

        LocalDate today = LocalDate.now();
        String body = mockMvc.perform(get("/api/v1/reports/profit-loss")
                        .param("from", today.minusDays(1).toString())
                        .param("to", today.plusDays(1).toString())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // Revenue nets to zero - both the original entry and its reversal count.
        // COGS is deliberately not reversed on refund (phase-5 documented policy).
        assertThat(body).contains("\"totalRevenue\":0");
        assertThat(body).contains("\"totalExpenses\":60.0000");
        assertThat(body).contains("\"netProfit\":-60.0000");
    }

    private long seedWorkedExampleSale(String token, long businessId) throws Exception {
        long serviceId = createService(token, "Haircut", "250.0000");
        long productId = createProduct(token, "Shampoo", "150.0000");
        seedStock(businessId, productId, "10", "60.0000");
        long saleId = draftSale(token, serviceId, productId);
        addPayment(token, saleId, "CASH", "250.0000", "cf-cash-" + saleId);
        addPayment(token, saleId, "EFT", "150.0000", "cf-eft-" + saleId);
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/complete")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        return saleId;
    }

    private void postExpense(String token, long businessId, String accountCode, String amount, String description) throws Exception {
        List<Account> accounts = accountRepository.findAllByBusinessId(businessId);
        long accountId = 0;
        for (Account account : accounts) {
            if (account.getAccountCode().equals(accountCode)) {
                accountId = account.getId();
            }
        }
        assertThat(accountId).as("account " + accountCode + " exists").isNotZero();
        mockMvc.perform(post("/api/v1/expenses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expenseAccountId\":" + accountId
                                + ",\"description\":\"" + description + "\""
                                + ",\"amount\":" + amount
                                + ",\"paymentMethod\":\"EFT\""
                                + ",\"expenseDate\":\"" + LocalDate.now() + "\"}"))
                .andExpect(status().isCreated());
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

    private long draftSale(String token, long serviceId, long productId) throws Exception {
        MvcResult sale = mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"itemType\":\"SERVICE\",\"serviceId\":" + serviceId + ",\"quantity\":1}"
                                + ",{\"itemType\":\"PRODUCT\",\"productId\":" + productId + ",\"quantity\":1}]}"))
                .andExpect(status().isCreated())
                .andReturn();
        return extractId(sale.getResponse().getContentAsString());
    }

    private void addPayment(String token, long saleId, String method, String amount, String key) throws Exception {
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/payments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"" + method + "\",\"amount\":" + amount
                                + ",\"idempotencyKey\":\"" + key + "\"}"))
                .andExpect(status().isCreated());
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
