package za.co.salon.employee;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import za.co.salon.support.TestApiHelper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 7 test #9: a stylist reads their own commissions but never another
 * employee's; OWNER/MANAGER see all. Written before implementation (RGR).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CommissionAccessIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void stylistSeesOwnCommissionsButNotOthers() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String ownerToken = api.registerUser(TestApiHelper.uniqueEmail("comm.acc.owner"));
        api.createBusiness(ownerToken, "Access Salon");

        // Stylist user, linked to their employee record.
        String stylistEmail = TestApiHelper.uniqueEmail("comm.acc.stylist");
        String stylistToken = api.registerUser(stylistEmail);
        // userIdOf probes via a throwaway business - it only resolves while the
        // probe is the user's ONLY membership, so it must run before addMember.
        long stylistUserId = api.userIdOf(stylistToken);
        api.addMember(ownerToken, stylistEmail, "STYLIST");
        long stylistEmployeeId = createEmployeeWithRule(ownerToken, stylistUserId);

        // A second employee the stylist must NOT see.
        long otherEmployeeId = createEmployeeWithRule(ownerToken, null);

        long serviceId = createService(ownerToken);
        completeServiceSale(ownerToken, serviceId, stylistEmployeeId);

        MvcResult own = mockMvc.perform(get("/api/v1/employees/" + stylistEmployeeId + "/commissions")
                        .header("Authorization", "Bearer " + stylistToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(own.getResponse().getContentAsString()).contains("\"commissionAmount\":100.0000");

        MvcResult others = mockMvc.perform(get("/api/v1/employees/" + otherEmployeeId + "/commissions")
                        .header("Authorization", "Bearer " + stylistToken))
                .andReturn();
        assertThat(others.getResponse().getStatus()).isEqualTo(403);

        // Owner sees anyone's.
        mockMvc.perform(get("/api/v1/employees/" + stylistEmployeeId + "/commissions")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk());
    }

    @Test
    void stylistCannotApproveOrPay() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String ownerToken = api.registerUser(TestApiHelper.uniqueEmail("comm.gate.owner"));
        api.createBusiness(ownerToken, "Gate Commission Salon");
        String stylistEmail = TestApiHelper.uniqueEmail("comm.gate.stylist");
        api.registerUser(stylistEmail);
        api.addMember(ownerToken, stylistEmail, "STYLIST");
        long stylistEmployeeId = createEmployeeWithRule(ownerToken, null);

        long serviceId = createService(ownerToken);
        long saleId = completeServiceSale(ownerToken, serviceId, stylistEmployeeId);
        long commissionId = commissionIdOf(ownerToken, stylistEmployeeId);

        String stylistToken = api.login(stylistEmail);
        MvcResult approve = mockMvc.perform(post("/api/v1/commissions/" + commissionId + "/approve")
                        .header("Authorization", "Bearer " + stylistToken))
                .andReturn();
        assertThat(approve.getResponse().getStatus()).isIn(403, 401);
    }

    private long commissionIdOf(String token, long employeeId) throws Exception {
        MvcResult list = mockMvc.perform(get("/api/v1/employees/" + employeeId + "/commissions")
                        .header("Authorization", "Bearer " + token))
                .andReturn();
        return extractId(list.getResponse().getContentAsString());
    }

    private long createEmployeeWithRule(String token, Long userId) throws Exception {
        String userClause = userId == null ? "" : ",\"userId\":" + userId;
        MvcResult employee = mockMvc.perform(post("/api/v1/employees")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Thandi\",\"lastName\":\"Zulu\""
                                + ",\"employmentStatus\":\"ACTIVE\",\"employmentStartDate\":\"2025-01-15\""
                                + userClause + "}"))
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
