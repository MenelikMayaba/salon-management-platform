package za.co.salon.employee;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import za.co.salon.sales.entity.SaleItem;
import za.co.salon.sales.repository.SaleItemRepository;
import za.co.salon.support.TestApiHelper;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 7 tests #1, #3, #4: commission accrual inside sale completion.
 * Rates are FRACTIONS throughout (0.2000 = 20%) - the math in blueprint 8.4
 * multiplies directly, and the snapshot copies the rule verbatim.
 * Written before implementation (RGR).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CommissionRecordingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SaleItemRepository saleItemRepository;

    @Autowired
    private za.co.salon.employee.repository.CommissionRepository commissionRepository;

    @Test
    void completedServiceProducesPendingCommissionWithSnapshots() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("comm.basic"));
        api.createBusiness(token, "Commission Salon");
        long employeeId = createEmployeeWithRule(token, "0.2000", "2020-01-01", null);
        long serviceId = createService(token, "500.0000");

        long saleId = completeServiceSale(token, serviceId, employeeId, "500.0000");

        SaleItem item = soleItemOf(saleId);
        List<za.co.salon.employee.entity.Commission> commissions = commissionRepository.findAllBySaleItemId(item.getId());
        assertThat(commissions).hasSize(1);
        za.co.salon.employee.entity.Commission commission = commissions.get(0);
        assertThat(commission.getStatus()).isEqualTo(za.co.salon.employee.entity.Commission.Status.PENDING);
        assertThat(commission.getCommissionableAmount().compareTo(new BigDecimal("500.0000"))).isZero();
        assertThat(commission.getPercentageSnapshot().compareTo(new BigDecimal("0.2000"))).isZero();
        assertThat(commission.getCommissionAmount().compareTo(new BigDecimal("100.0000"))).isZero();
        assertThat(commission.getEmployeeId()).isEqualTo(employeeId);
        assertThat(commission.getCommissionRuleId()).isNotNull();
    }

    @Test
    void noMatchingRuleMeansNoCommissionAndNoError() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("comm.norule"));
        api.createBusiness(token, "No Rule Salon");
        // Employee exists but the rule expired long before the sale date.
        long employeeId = createEmployeeWithRule(token, "0.2000", "2020-01-01", "2020-12-31");
        long serviceId = createService(token, "500.0000");

        long saleId = completeServiceSale(token, serviceId, employeeId, "500.0000");

        SaleItem item = soleItemOf(saleId);
        assertThat(commissionRepository.findAllBySaleItemId(item.getId()))
                .as("expired rule earns nothing - and the sale still completes").isEmpty();
    }

    @Test
    void productLinesEarnNothingEvenWithEmployeeSet() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("comm.product"));
        long businessId = api.createBusiness(token, "Product Commission Salon");
        long employeeId = createEmployeeWithRule(token, "0.2000", "2020-01-01", null);
        long productId = createProduct(token);

        // Seed stock so the sale can complete.
        za.co.salon.inventory.entity.ProductStockBalance balance = balanceRepository()
                .findByBusinessIdAndProductId(businessId, productId).orElseThrow();
        balance.setQuantityOnHand(new BigDecimal("5"));
        balanceRepository().save(balance);

        MvcResult sale = mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"itemType\":\"PRODUCT\",\"productId\":" + productId
                                + ",\"quantity\":1,\"employeeId\":" + employeeId + "}]}"))
                .andExpect(status().isCreated())
                .andReturn();
        long saleId = extractId(sale.getResponse().getContentAsString());
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/payments")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"CASH\",\"amount\":150.0000,\"idempotencyKey\":\"p" + saleId + "\"}"))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/sales/" + saleId + "/complete")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        SaleItem item = soleItemOf(saleId);
        assertThat(commissionRepository.findAllBySaleItemId(item.getId()))
                .as("product lines never earn commission").isEmpty();
    }

    @Autowired
    private za.co.salon.inventory.repository.ProductStockBalanceRepository productStockBalanceRepository;

    private za.co.salon.inventory.repository.ProductStockBalanceRepository balanceRepository() {
        return productStockBalanceRepository;
    }

    private SaleItem soleItemOf(long saleId) {
        List<SaleItem> items = saleItemRepository.findAllBySaleId(saleId);
        assertThat(items).hasSize(1);
        return items.get(0);
    }

    private long createEmployeeWithRule(String token, String rate, String effectiveFrom, String effectiveTo) throws Exception {
        MvcResult employee = mockMvc.perform(post("/api/v1/employees")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Thandi\",\"lastName\":\"Zulu\""
                                + ",\"employmentStatus\":\"ACTIVE\",\"employmentStartDate\":\"2025-01-15\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        long employeeId = extractId(employee.getResponse().getContentAsString());
        String toClause = effectiveTo == null ? "" : ",\"effectiveTo\":\"" + effectiveTo + "\"";
        mockMvc.perform(post("/api/v1/employees/" + employeeId + "/commission-rules")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"percentageRate\":" + rate + ",\"effectiveFrom\":\"" + effectiveFrom + "\"" + toClause + "}"))
                .andExpect(status().isCreated());
        return employeeId;
    }

    private long createService(String token, String price) throws Exception {
        MvcResult category = mockMvc.perform(post("/api/v1/service-categories")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Hair\"}"))
                .andReturn();
        long categoryId = extractId(category.getResponse().getContentAsString());
        MvcResult service = mockMvc.perform(post("/api/v1/services")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":" + categoryId + ",\"name\":\"Cut\""
                                + ",\"durationMinutes\":30,\"price\":" + price + "}"))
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
                        .content("{\"categoryId\":" + categoryId + ",\"name\":\"Shampoo\",\"sellingPrice\":150.0000}"))
                .andReturn();
        return extractId(product.getResponse().getContentAsString());
    }

    private long completeServiceSale(String token, long serviceId, long employeeId, String amount) throws Exception {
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
                        .content("{\"paymentMethod\":\"CASH\",\"amount\":" + amount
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
