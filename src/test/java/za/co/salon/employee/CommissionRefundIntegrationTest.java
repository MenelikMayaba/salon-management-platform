package za.co.salon.employee;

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
import za.co.salon.finance.entity.JournalEntry;
import za.co.salon.finance.repository.JournalEntryRepository;
import za.co.salon.sales.entity.SaleItem;
import za.co.salon.sales.repository.SaleItemRepository;
import za.co.salon.support.TestApiHelper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 7 test #6: refunding a sale reverses its commissions. PENDING rows flip
 * silently; APPROVED rows reverse their approval entry in the ledger; a PAID
 * commission blocks the refund entirely (clawback is manual - documented policy).
 * Written before implementation (RGR).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CommissionRefundIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SaleItemRepository saleItemRepository;

    @Autowired
    private CommissionRepository commissionRepository;

    @Autowired
    private JournalEntryRepository entryRepository;

    @Test
    void fullRefundReversesApprovedCommissionAndItsEntry() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("comm.refund"));
        long businessId = api.createBusiness(token, "Refund Commission Salon");
        long employeeId = createEmployeeWithRule(token);
        long serviceId = createService(token);
        long saleId = completeServiceSale(token, serviceId, employeeId);
        Commission commission = soleCommission(saleId);

        mockMvc.perform(post("/api/v1/commissions/" + commission.getId() + "/approve")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/sales/" + saleId + "/refunds")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":500.0000,\"reason\":\"Customer unhappy\",\"paymentMethod\":\"CASH\"}"))
                .andExpect(status().isCreated());

        Commission reversed = commissionRepository.findById(commission.getId()).orElseThrow();
        assertThat(reversed.getStatus()).isEqualTo(Commission.Status.REVERSED);

        // The approval entry must itself be reversed - the expense does not survive the refund.
        JournalEntry approval = entryRepository
                .findByBusinessIdAndSourceTypeAndSourceId(businessId, "COMMISSION_APPROVAL", commission.getId())
                .orElseThrow();
        assertThat(approval.getStatus()).isEqualTo(JournalEntry.Status.REVERSED);
    }

    @Test
    void paidCommissionBlocksRefund() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("comm.paidblock"));
        api.createBusiness(token, "Paid Block Salon");
        long employeeId = createEmployeeWithRule(token);
        long serviceId = createService(token);
        long saleId = completeServiceSale(token, serviceId, employeeId);
        Commission commission = soleCommission(saleId);

        mockMvc.perform(post("/api/v1/commissions/" + commission.getId() + "/approve")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/commissions/" + commission.getId() + "/pay")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        MvcResult refund = mockMvc.perform(post("/api/v1/sales/" + saleId + "/refunds")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":500.0000,\"reason\":\"too late\",\"paymentMethod\":\"CASH\"}"))
                .andReturn();
        assertThat(refund.getResponse().getStatus())
                .as("refund against a PAID commission must be rejected").isIn(409, 422);

        assertThat(commissionRepository.findById(commission.getId()).orElseThrow().getStatus())
                .as("commission stays PAID").isEqualTo(Commission.Status.PAID);
    }

    private Commission soleCommission(long saleId) {
        List<SaleItem> items = saleItemRepository.findAllBySaleId(saleId);
        assertThat(items).hasSize(1);
        List<Commission> commissions = commissionRepository.findAllBySaleItemId(items.get(0).getId());
        assertThat(commissions).hasSize(1);
        return commissions.get(0);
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
