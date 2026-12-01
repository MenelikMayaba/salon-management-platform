package za.co.salon.employee;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import za.co.salon.catalogue.entity.CommissionRule;
import za.co.salon.catalogue.repository.CommissionRuleRepository;
import za.co.salon.employee.entity.Commission;
import za.co.salon.employee.repository.CommissionRepository;
import za.co.salon.finance.entity.Account;
import za.co.salon.finance.entity.JournalEntry;
import za.co.salon.finance.entity.JournalEntryLine;
import za.co.salon.finance.repository.AccountRepository;
import za.co.salon.finance.repository.JournalEntryLineRepository;
import za.co.salon.finance.repository.JournalEntryRepository;
import za.co.salon.sales.entity.SaleItem;
import za.co.salon.sales.repository.SaleItemRepository;
import za.co.salon.support.TestApiHelper;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 7 tests #2 and #5: snapshots are history (rule edits never rewrite
 * existing commissions), and the PENDING to APPROVED to PAID state machine
 * produces both 8.4 journal entries. Written before implementation (RGR).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CommissionLifecycleIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SaleItemRepository saleItemRepository;

    @Autowired
    private CommissionRepository commissionRepository;

    @Autowired
    private CommissionRuleRepository ruleRepository;

    @Autowired
    private JournalEntryRepository entryRepository;

    @Autowired
    private JournalEntryLineRepository lineRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Test
    void ruleEditLeavesExistingCommissionUntouched() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("comm.snapshot"));
        api.createBusiness(token, "Snapshot Salon");
        long employeeId = createEmployeeWithRule(token, "0.2000");
        long serviceId = createService(token);

        long saleId = completeServiceSale(token, serviceId, employeeId);
        Commission original = soleCommission(saleId);
        assertThat(original.getCommissionAmount().compareTo(new BigDecimal("100.0000"))).isZero();

        // Rate changes to 30%: history must not move, but the NEXT sale uses it.
        CommissionRule rule = ruleRepository.findById(original.getCommissionRuleId()).orElseThrow();
        rule.setPercentageRate(new BigDecimal("0.3000"));
        ruleRepository.save(rule);

        Commission afterEdit = commissionRepository.findById(original.getId()).orElseThrow();
        assertThat(afterEdit.getPercentageSnapshot().compareTo(new BigDecimal("0.2000")))
                .as("snapshot rate is frozen at accrual time").isZero();
        assertThat(afterEdit.getCommissionAmount().compareTo(new BigDecimal("100.0000"))).isZero();

        long secondSaleId = completeServiceSale(token, serviceId, employeeId);
        Commission second = soleCommission(secondSaleId);
        assertThat(second.getPercentageSnapshot().compareTo(new BigDecimal("0.3000"))).isZero();
        assertThat(second.getCommissionAmount().compareTo(new BigDecimal("150.0000"))).isZero();
    }

    @Test
    void approveThenPayProducesBothLedgerEntries() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("comm.lifecycle"));
        long businessId = api.createBusiness(token, "Lifecycle Salon");
        long employeeId = createEmployeeWithRule(token, "0.2000");
        long serviceId = createService(token);
        long saleId = completeServiceSale(token, serviceId, employeeId);
        Commission commission = soleCommission(saleId);

        // Pay before approve must be rejected.
        MvcResult earlyPay = mockMvc.perform(post("/api/v1/commissions/" + commission.getId() + "/pay")
                        .header("Authorization", "Bearer " + token))
                .andReturn();
        assertThat(earlyPay.getResponse().getStatus()).isIn(409, 422);

        mockMvc.perform(post("/api/v1/commissions/" + commission.getId() + "/approve")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        assertThat(commissionRepository.findById(commission.getId()).orElseThrow().getStatus())
                .isEqualTo(Commission.Status.APPROVED);

        // Approval recognizes the expense: DR 5300 / CR 2200, R100 each way.
        JournalEntry approval = entryRepository
                .findByBusinessIdAndSourceTypeAndSourceId(businessId, "COMMISSION_APPROVAL", commission.getId())
                .orElseThrow(() -> new AssertionError("missing approval entry"));
        assertLines(approval, new String[][]{{"5300", "100.0000", "0"}, {"2200", "0", "100.0000"}});

        mockMvc.perform(post("/api/v1/commissions/" + commission.getId() + "/pay")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        assertThat(commissionRepository.findById(commission.getId()).orElseThrow().getStatus())
                .isEqualTo(Commission.Status.PAID);

        // Payment clears the payable against bank: DR 2200 / CR 1010.
        JournalEntry payment = entryRepository
                .findByBusinessIdAndSourceTypeAndSourceId(businessId, "COMMISSION_PAYMENT", commission.getId())
                .orElseThrow(() -> new AssertionError("missing payment entry"));
        assertLines(payment, new String[][]{{"2200", "100.0000", "0"}, {"1010", "0", "100.0000"}});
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

    private Commission soleCommission(long saleId) {
        List<SaleItem> items = saleItemRepository.findAllBySaleId(saleId);
        assertThat(items).hasSize(1);
        List<Commission> commissions = commissionRepository.findAllBySaleItemId(items.get(0).getId());
        assertThat(commissions).hasSize(1);
        return commissions.get(0);
    }

    private long createEmployeeWithRule(String token, String rate) throws Exception {
        MvcResult employee = mockMvc.perform(post("/api/v1/employees")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Thandi\",\"lastName\":\"Zulu\""
                                + ",\"employmentStatus\":\"ACTIVE\",\"employmentStartDate\":\"2025-01-15\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        long employeeId = extractId(employee.getResponse().getContentAsString());
        mockMvc.perform(post("/api/v1/employees/" + employeeId + "/commission-rules")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"percentageRate\":" + rate + ",\"effectiveFrom\":\"2020-01-01\"}"))
                .andExpect(status().isCreated());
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
                .andExpect(status().isCreated())
                .andReturn();
        long saleId = extractId(sale.getResponse().getContentAsString());
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/payments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"CASH\",\"amount\":500.0000"
                                + ",\"idempotencyKey\":\"p" + saleId + "\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/complete")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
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
