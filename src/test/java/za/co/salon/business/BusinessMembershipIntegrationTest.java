package za.co.salon.business;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import za.co.salon.business.entity.BusinessMember;
import za.co.salon.business.repository.BusinessMemberRepository;
import za.co.salon.support.TestApiHelper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BusinessMembershipIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BusinessMemberRepository memberRepository;

    @Test
    void membershipsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/businesses/memberships"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void userWithoutMembershipsGetsEmptyList() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("membership.none"));

        MvcResult result = mockMvc.perform(get("/api/v1/businesses/memberships")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).isEqualTo("[]");
    }

    @Test
    void businessCreatorSeesOwnerMembershipWithoutBusinessHeader() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("membership.owner"));
        long businessId = api.createBusiness(token, "Membership Salon");

        MvcResult result = mockMvc.perform(get("/api/v1/businesses/memberships")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body).contains("\"businessId\":" + businessId);
        assertThat(body).contains("Membership Salon");
        assertThat(body).contains("OWNER");
        assertThat(body).contains("ACTIVE");
    }

    @Test
    void multiBusinessUserSeesCorrectRoleForEachBusiness() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String ownerToken = api.registerUser(TestApiHelper.uniqueEmail("membership.multi.owner"));
        long ownerBusinessId = api.createBusiness(ownerToken, "Owner Salon");
        String memberEmail = TestApiHelper.uniqueEmail("membership.multi.member");
        String memberToken = api.registerUser(memberEmail);
        long memberBusinessId = api.createBusiness(memberToken, "Member Salon");
        api.addMember(ownerToken, memberEmail, "RECEPTIONIST");

        MvcResult result = mockMvc.perform(get("/api/v1/businesses/memberships")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body).contains("\"businessId\":" + ownerBusinessId);
        assertThat(body).contains("\"businessId\":" + memberBusinessId);
        assertThat(body).contains("Owner Salon");
        assertThat(body).contains("Member Salon");
        assertThat(body).contains("RECEPTIONIST");
        assertThat(body).contains("OWNER");
    }

    @Test
    void suspendedMembershipsAreNotReturned() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String token = api.registerUser(TestApiHelper.uniqueEmail("membership.suspended"));
        long businessId = api.createBusiness(token, "Suspended Salon");
        long userId = api.userIdOf(token);
        BusinessMember membership = memberRepository.findByUserIdAndBusinessId(userId, businessId).orElseThrow();
        membership.setStatus(BusinessMember.Status.SUSPENDED);
        memberRepository.save(membership);

        MvcResult result = mockMvc.perform(get("/api/v1/businesses/memberships")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).isEqualTo("[]");
    }
}
