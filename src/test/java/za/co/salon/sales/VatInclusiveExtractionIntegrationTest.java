package za.co.salon.sales;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import za.co.salon.employee.entity.Commission;
import za.co.salon.employee.repository.CommissionRepository;
import za.co.salon.finance.entity.Account;
import za.co.salon.finance.entity.JournalEntry;
import za.co.salon.finance.entity.JournalEntryLine;
import za.co.salon.finance.repository.AccountRepository;
import za.co.salon.finance.repository.JournalEntryLineRepository;
import za.co.salon.finance.repository.JournalEntryRepository;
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
 * Phase 9 slice A1: prices are TAX-INCLUSIVE per the owner's section-12 decision.
 * VAT-registered businesses extract the included VAT (net = gross / 1+rate);
 * non-registered businesses charge no VAT at all even when items carry tax codes.
 * Written before implementation (RGR).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class VatInclusiveExtractionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JournalEntryRepository entryRepository;

    @Autowired
    private JournalEntryLineRepository lineRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private SaleItemRepository saleItemRepository;

    @Autowired
    private CommissionRepository commissionRepository;

    @Test
    void registeredBusinessExtractsIncludedVat() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("vat.reg"));
        long businessId = createBusiness(token, true);
        long taxCodeId = createTaxCode(token);
        long serviceId = createTaxedService(token, taxCodeId, "115.0000");

        MvcResult sale = mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"itemType\":\"SERVICE\",\"serviceId\":" + serviceId + ",\"quantity\":1}]}"))
                .andExpect(status().isCreated())
                .andReturn();
        String draftBody = sale.getResponse().getContentAsString();
        long saleId = extractId(draftBody);

        // Price IS the total: 115 inclusive of 15% VAT -> net 100, tax 15.
        assertThat(draftBody).contains("\"totalAmount\":115.0000");
        assertThat(draftBody).contains("\"taxAmount\":15.0000");

        mockMvc.perform(post("/api/v1/sales/" + saleId + "/payments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"CASH\",\"amount\":115.0000,\"idempotencyKey\":\"vat-p1\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/complete")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        // Recognition: revenue posts NET of VAT, the VAT portion credits 2300.
        JournalEntry recognition = entryRepository
                .findByBusinessIdAndSourceTypeAndSourceId(businessId, "SALE", saleId)
                .orElseThrow(() -> new AssertionError("missing recognition entry"));
        assertLines(recognition, new String[][]{
                {"1100", "115.0000", "0"}, {"4000", "0", "100.0000"}, {"2300", "0", "15.0000"}});
    }

    @Test
    void nonRegisteredBusinessChargesNoVatEvenOnCodedItems() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("vat.nonreg"));
        long businessId = createBusiness(token, false);
        long taxCodeId = createTaxCode(token);
        long serviceId = createTaxedService(token, taxCodeId, "115.0000");

        MvcResult sale = mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"itemType\":\"SERVICE\",\"serviceId\":" + serviceId + ",\"quantity\":1}]}"))
                .andExpect(status().isCreated())
                .andReturn();
        String draftBody = sale.getResponse().getContentAsString();

        // Not VAT-registered: a R115 haircut is simply R115 of revenue, no extraction.
        assertThat(draftBody).contains("\"totalAmount\":115.0000");
        assertThat(draftBody).contains("\"taxAmount\":0.0000");

        long saleId = extractId(draftBody);
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/payments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"CASH\",\"amount\":115.0000,\"idempotencyKey\":\"vat-p2\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/complete")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        JournalEntry recognition = entryRepository
                .findByBusinessIdAndSourceTypeAndSourceId(businessId, "SALE", saleId)
                .orElseThrow(() -> new AssertionError("missing recognition entry"));
        assertLines(recognition, new String[][]{
                {"1100", "115.0000", "0"}, {"4000", "0", "115.0000"}});
    }

    @Test
    void commissionBaseExcludesExtractedVat() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("vat.comm"));
        createBusiness(token, true);
        long taxCodeId = createTaxCode(token);
        long serviceId = createTaxedService(token, taxCodeId, "115.0000");
        long employeeId = createEmployeeWithRule(token);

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
                        .content("{\"paymentMethod\":\"CASH\",\"amount\":115.0000,\"idempotencyKey\":\"vat-p3\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/complete")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        // 20% of the NET 100, never of the VAT-inclusive 115: exactly R20.
        List<za.co.salon.sales.entity.SaleItem> items = saleItemRepository.findAllBySaleId(saleId);
        List<Commission> commissions = commissionRepository.findAllBySaleItemId(items.get(0).getId());
        assertThat(commissions).hasSize(1);
        assertThat(commissions.get(0).getCommissionableAmount().compareTo(new BigDecimal("100.0000"))).isZero();
        assertThat(commissions.get(0).getCommissionAmount().compareTo(new BigDecimal("20.0000"))).isZero();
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

    private long createBusiness(String token, boolean vatRegistered) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/businesses")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"VAT Test Salon\",\"addressLine1\":\"1 Main\",\"city\":\"JHB\""
                                + ",\"province\":\"GP\",\"vatRegistered\":" + vatRegistered + "}"))
                .andExpect(status().isCreated())
                .andReturn();
        return extractId(result.getResponse().getContentAsString());
    }

    private long createTaxCode(String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/tax-codes")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"VAT\",\"rate\":15.0000,\"taxType\":\"VAT\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return extractId(result.getResponse().getContentAsString());
    }

    private long createTaxedService(String token, long taxCodeId, String price) throws Exception {
        MvcResult category = mockMvc.perform(post("/api/v1/service-categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Hair\"}"))
                .andReturn();
        long categoryId = extractId(category.getResponse().getContentAsString());
        MvcResult service = mockMvc.perform(post("/api/v1/services")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":" + categoryId + ",\"name\":\"Cut\",\"durationMinutes\":30"
                                + ",\"price\":" + price + ",\"taxCodeId\":" + taxCodeId + "}"))
                .andReturn();
        return extractId(service.getResponse().getContentAsString());
    }

    private long createEmployeeWithRule(String token) throws Exception {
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
                        .content("{\"percentageRate\":0.2000,\"effectiveFrom\":\"2020-01-01\"}"))
                .andExpect(status().isCreated());
        return employeeId;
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
