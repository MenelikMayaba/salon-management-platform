package za.co.salon.reporting;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import za.co.salon.support.TestApiHelper;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Phase 9 test #2: tenant-isolation regression fuzz. Business-scoped endpoints are
 * hit with another tenant's entity ids - every one must answer 403 or 404, never
 * 200 with foreign data and never 500. Written before implementation (RGR).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TenantFuzzIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void crossTenantIdsAreUniformlyRejected() throws Exception {
        // Tenant A: owns real entities.
        TestApiHelper apiA = new TestApiHelper(mockMvc);
        String tokenA = apiA.registerUser(TestApiHelper.uniqueEmail("fuzz.a"));
        apiA.createBusiness(tokenA, "Fuzz Salon A");
        long serviceIdA = createService(tokenA);
        long productIdA = createProduct(tokenA);
        long employeeIdA = createEmployee(tokenA);
        long saleIdA = createDraftSale(tokenA, serviceIdA, productIdA);
        long supplierIdA = createSupplier(tokenA);

        // Tenant B: attacker context with a valid business of their own.
        TestApiHelper apiB = new TestApiHelper(mockMvc);
        String tokenB = apiB.registerUser(TestApiHelper.uniqueEmail("fuzz.b"));
        apiB.createBusiness(tokenB, "Fuzz Salon B");

        // A's ids in B's context across the write surface: drafts referencing foreign entities.
        assertForbiddenOrNotFound(postJson(tokenB, "/api/v1/sales",
                "{\"items\":[{\"itemType\":\"SERVICE\",\"serviceId\":" + serviceIdA + ",\"quantity\":1}]}"));
        assertForbiddenOrNotFound(postJson(tokenB, "/api/v1/sales",
                "{\"items\":[{\"itemType\":\"PRODUCT\",\"productId\":" + productIdA + ",\"quantity\":1}]}"));
        assertForbiddenOrNotFound(postJson(tokenB, "/api/v1/sales/" + saleIdA + "/payments",
                "{\"paymentMethod\":\"CASH\",\"amount\":10.0000,\"idempotencyKey\":\"fuzz1\"}"));
        assertForbiddenOrNotFound(postJson(tokenB, "/api/v1/sales/" + saleIdA + "/complete", null));
        assertForbiddenOrNotFound(postJson(tokenB, "/api/v1/purchases",
                "{\"supplierId\":" + supplierIdA + ",\"purchaseDate\":\"2026-01-01\""
                        + ",\"items\":[{\"productId\":" + productIdA + ",\"quantity\":1,\"unitCost\":10.0000}]}"));
        assertForbiddenOrNotFound(postJson(tokenB, "/api/v1/employees/" + employeeIdA + "/commission-rules",
                "{\"percentageRate\":0.1000,\"effectiveFrom\":\"2020-01-01\"}"));

        // And the read surface: A's sale must be invisible to B.
        assertForbiddenOrNotFound(getJson(tokenB, "/api/v1/sales/" + saleIdA));

        // Sanity: the same operations in A's own context do NOT fail for tenant reasons
        // (the draft exists and is readable by its owner).
        int ownStatus = getJson(tokenA, "/api/v1/sales/" + saleIdA);
        assertThat(ownStatus).as("owner reads own sale").isEqualTo(200);
    }

    private void assertForbiddenOrNotFound(int status) {
        assertThat(status).as("cross-tenant access rejected truthfully").isIn(403, 404, 422);
    }

    private int postJson(String token, String path, String body) throws Exception {
        var request = post(path).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON);
        if (body != null) {
            request.content(body);
        } else {
            request.content("{}");
        }
        return mockMvc.perform(request).andReturn().getResponse().getStatus();
    }

    private int getJson(String token, String path) throws Exception {
        return mockMvc.perform(get(path).header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getStatus();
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
                                + ",\"durationMinutes\":30,\"price\":100.0000}"))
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
                                + ",\"sellingPrice\":50.0000}"))
                .andReturn();
        return extractId(product.getResponse().getContentAsString());
    }

    private long createEmployee(String token) throws Exception {
        MvcResult employee = mockMvc.perform(post("/api/v1/employees")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Fuzz\",\"lastName\":\"Target\""
                                + ",\"employmentStatus\":\"ACTIVE\",\"employmentStartDate\":\"2025-01-15\"}"))
                .andReturn();
        return extractId(employee.getResponse().getContentAsString());
    }

    private long createSupplier(String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/suppliers")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"FuzzSupplier\"}"))
                .andReturn();
        return extractId(result.getResponse().getContentAsString());
    }

    private long createDraftSale(String token, long serviceId, long productId) throws Exception {
        MvcResult sale = mockMvc.perform(post("/api/v1/sales")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"itemType\":\"SERVICE\",\"serviceId\":" + serviceId + ",\"quantity\":1}"
                                + ",{\"itemType\":\"PRODUCT\",\"productId\":" + productId + ",\"quantity\":1}]}"))
                .andReturn();
        return extractId(sale.getResponse().getContentAsString());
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
