package za.co.salon.audit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import za.co.salon.support.TestApiHelper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Closes the audit-coverage gap: employee CRUD and commission-rule changes are
 * sensitive actions under the production-readiness spec, and the MDC trace id
 * must round-trip on responses so logs correlate. Written before wiring (RGR).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuditGapIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Test
    void employeeCreationIsAudited() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("audit.emp"));
        long businessId = api.createBusiness(token, "Audit Employee Salon");

        MvcResult result = mockMvc.perform(post("/api/v1/employees")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Audited\",\"lastName\":\"Stylist\""
                                + ",\"employmentStatus\":\"ACTIVE\",\"employmentStartDate\":\"2025-01-15\"}"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(201);

        List<AuditLog> rows = auditLogRepository
                .findAllByBusinessIdAndActionOrderByCreatedAtDesc(businessId, "EMPLOYEE_CREATED");
        assertThat(rows).as("employee creation writes an audit row").hasSize(1);
        AuditLog row = rows.get(0);
        assertThat(row.getEntityType()).isEqualTo("Employee");
        assertThat(row.getNewValues()).containsEntry("firstName", "Audited");
    }

    @Test
    void commissionRuleCreationIsAudited() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("audit.rule"));
        long businessId = api.createBusiness(token, "Audit Rule Salon");
        long employeeId = createEmployee(token);

        MvcResult result = mockMvc.perform(post("/api/v1/employees/" + employeeId + "/commission-rules")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"percentageRate\":0.1500,\"effectiveFrom\":\"2025-01-01\",\"active\":true}"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(201);

        List<AuditLog> rows = auditLogRepository
                .findAllByBusinessIdAndActionOrderByCreatedAtDesc(businessId, "COMMISSION_RULE_CREATED");
        assertThat(rows).as("commission-rule creation writes an audit row").hasSize(1);
        Map<String, Object> values = rows.get(0).getNewValues();
        assertThat(values).containsEntry("percentageRate", "0.1500");
    }

    @Test
    void commissionRuleUpdateIsAudited() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("audit.rule.update"));
        long businessId = api.createBusiness(token, "Audit Rule Update Salon");
        long employeeId = createEmployee(token);
        long ruleId = createCommissionRule(token, employeeId);

        MvcResult result = mockMvc.perform(put("/api/v1/employees/" + employeeId + "/commission-rules/" + ruleId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"percentageRate\":0.2000,\"effectiveFrom\":\"2025-01-01\",\"active\":true}"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);

        List<AuditLog> rows = auditLogRepository
                .findAllByBusinessIdAndActionOrderByCreatedAtDesc(businessId, "COMMISSION_RULE_UPDATED");
        assertThat(rows).as("commission-rule update writes an audit row").hasSize(1);
        AuditLog row = rows.get(0);
        assertThat(row.getEntityType()).isEqualTo("CommissionRule");
        assertThat(row.getOldValues()).containsEntry("percentageRate", "0.1500");
        assertThat(row.getNewValues()).containsEntry("percentageRate", "0.2000");
    }

    @Test
    void responsesCarryTheTraceIdHeader() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("audit.trace"));

        MvcResult result = mockMvc.perform(post("/api/v1/businesses")
                        .header("Authorization", "Bearer " + token)
                        .header("X-Trace-Id", "trace-test-fixed-id")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Trace Salon\",\"timezone\":\"Africa/Johannesburg\",\"currency\":\"ZAR\"}"))
                .andReturn();

        String echoed = result.getResponse().getHeader("X-Trace-Id");
        assertThat(echoed)
                .as("caller-supplied trace id is propagated back for log correlation")
                .isEqualTo("trace-test-fixed-id");
    }

    private long createCommissionRule(String token, long employeeId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/employees/" + employeeId + "/commission-rules")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"percentageRate\":0.1500,\"effectiveFrom\":\"2025-01-01\",\"active\":true}"))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(201);
        return extractId(result.getResponse().getContentAsString());
    }

    private long createEmployee(String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/employees")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Rule\",\"lastName\":\"Target\""
                                + ",\"employmentStatus\":\"ACTIVE\",\"employmentStartDate\":\"2025-01-15\"}"))
                .andReturn();
        return extractId(result.getResponse().getContentAsString());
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
