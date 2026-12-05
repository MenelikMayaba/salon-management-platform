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

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 8 tests #1 and #3: the seeded-scenario P&amp;L matches hand-computed values,
 * and every total reconciles against an independent raw SUM over journal_entry_lines.
 * Written before implementation (RGR).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProfitLossReportIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductStockBalanceRepository balanceRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void seededScenarioProducesHandComputedProfitAndLoss() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("report.pl"));
        long businessId = api.createBusiness(token, "Reporting Salon");
        seedWorkedExampleSale(token, businessId);
        postExpense(token, businessId, "5100", "2000.0000", "Rent for the month");

        LocalDate today = LocalDate.now();
        MvcResult result = mockMvc.perform(get("/api/v1/reports/profit-loss")
                        .param("from", today.minusDays(1).toString())
                        .param("to", today.plusDays(1).toString())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        String body = result.getResponse().getContentAsString();

        // Hand-computed from blueprint 8.1: revenue 250 + 150 = 400,
        // expenses 60 (COGS) + 2000 (rent) = 2060, net profit -1660.
        assertThat(body).contains("\"totalRevenue\":400");
        assertThat(body).contains("\"totalExpenses\":2060");
        assertThat(body).contains("\"netProfit\":-1660");
        assertThat(body).contains("\"generatedAt\"");

        // Per-account lines exist with exact amounts.
        assertThat(body).contains("4000");
        assertThat(body).contains("4100");
        assertThat(body).contains("5000");
        assertThat(body).contains("5100");
    }

    @Test
    void reportTotalsReconcileAgainstIndependentLedgerSum() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("report.recon"));
        long businessId = api.createBusiness(token, "Reconciliation Salon");
        seedWorkedExampleSale(token, businessId);
        postExpense(token, businessId, "5100", "2000.0000", "Rent for the month");

        LocalDate today = LocalDate.now();
        MvcResult result = mockMvc.perform(get("/api/v1/reports/profit-loss")
                        .param("from", today.minusDays(1).toString())
                        .param("to", today.plusDays(1).toString())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        String body = result.getResponse().getContentAsString();

        // Independent recomputation: raw aggregation straight over the ledger,
        // no service code involved.
        BigDecimal revenueSum = rawNetByType(businessId, "REVENUE", true, today.minusDays(1), today.plusDays(1));
        BigDecimal expenseSum = rawNetByType(businessId, "EXPENSE", false, today.minusDays(1), today.plusDays(1));
        assertThat(revenueSum.compareTo(new BigDecimal("400.0000"))).isZero();
        assertThat(expenseSum.compareTo(new BigDecimal("2060.0000"))).isZero();

        // The report must match the independent computation exactly.
        assertThat(body).contains("\"totalRevenue\":" + compact(revenueSum));
        assertThat(body).contains("\"totalExpenses\":" + compact(expenseSum));
    }

    private String compact(BigDecimal value) {
        // Jackson serializes 400.0000 as 400.0000; compare as the exact plain string.
        return value.setScale(4).toPlainString();
    }

    private BigDecimal rawNetByType(long businessId, String type, boolean creditNormal,
                                    LocalDate from, LocalDate to) {
        String netExpression = creditNormal ? "SUM(l.credit) - SUM(l.debit)" : "SUM(l.debit) - SUM(l.credit)";
        List<?> rows = entityManager.createQuery(
                        "SELECT a.accountCode, " + netExpression
                                + " FROM JournalEntryLine l"
                                + " JOIN JournalEntry e ON l.journalEntryId = e.id"
                                + " JOIN Account a ON l.accountId = a.id"
                                + " WHERE e.businessId = :businessId AND e.status IN (za.co.salon.finance.entity.JournalEntry.Status.POSTED, za.co.salon.finance.entity.JournalEntry.Status.REVERSED)"
                                + " AND e.postingDate BETWEEN :from AND :to AND a.accountType = za.co.salon.finance.entity.Account.AccountType." + type
                                + " GROUP BY a.accountCode")
                .setParameter("businessId", businessId)
                .setParameter("from", from)
                .setParameter("to", to)
                .getResultList();
        BigDecimal total = BigDecimal.ZERO;
        for (Object row : rows) {
            Object[] pair = (Object[]) row;
            if (pair[1] != null) {
                total = total.add((BigDecimal) pair[1]);
            }
        }
        return total;
    }

    private void seedWorkedExampleSale(String token, long businessId) throws Exception {
        long serviceId = createService(token, "Haircut", "250.0000");
        long productId = createProduct(token, "Shampoo", "150.0000");
        seedStock(businessId, productId, "10", "60.0000");
        long saleId = draftSale(token, serviceId, productId);
        addPayment(token, saleId, "CASH", "250.0000", "pl-cash");
        addPayment(token, saleId, "EFT", "150.0000", "pl-eft");
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/complete")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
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
