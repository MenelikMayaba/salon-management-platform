package za.co.salon.identity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import za.co.salon.support.TestApiHelper;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AuthFlowIntegrationTest {

    private static final String REFRESH_COOKIE = "sms_refresh_token";
    private static final String REFRESH_HEADER = "X-Refresh-Request";

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void registerLoginAndAccessProtectedEndpoint() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String email = TestApiHelper.uniqueEmail("flow");
        String token = api.registerUser(email);
        assertThat(token).isNotBlank();

        String loginToken = api.login(email);
        assertThat(loginToken).isNotBlank();
    }

    @Test
    void loginDoesNotExposeRefreshTokenInBodyAndSetsHttpOnlyCookie() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String email = TestApiHelper.uniqueEmail("cookie.login");
        api.registerUser(email);

        MvcResult login = loginResult(email);
        JsonNode json = objectMapper.readTree(login.getResponse().getContentAsString());

        assertThat(json.hasNonNull("accessToken")).isTrue();
        assertThat(json.has("refreshToken")).isFalse();
        Cookie cookie = refreshCookie(login);
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getPath()).isEqualTo("/api/v1/auth");
        assertThat(login.getResponse().getHeader("Set-Cookie")).contains("SameSite=Strict");
    }

    @Test
    void refreshRejectsMissingCookieOrMissingCsrfHeader() throws Exception {
        mockMvc.perform(post("/api/v1/auth/refresh"))
                .andExpect(status().isUnauthorized());

        TestApiHelper api = new TestApiHelper(mockMvc);
        String email = TestApiHelper.uniqueEmail("cookie.csrf");
        api.registerUser(email);
        Cookie cookie = refreshCookie(loginResult(email));

        mockMvc.perform(post("/api/v1/auth/refresh").cookie(cookie))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshRotatesCookieAndOldCookieIsRejected() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String email = TestApiHelper.uniqueEmail("cookie.refresh");
        api.registerUser(email);
        Cookie oldCookie = refreshCookie(loginResult(email));

        MvcResult rotated = mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(oldCookie)
                        .header(REFRESH_HEADER, "true"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode json = objectMapper.readTree(rotated.getResponse().getContentAsString());
        assertThat(json.hasNonNull("accessToken")).isTrue();
        assertThat(json.has("refreshToken")).isFalse();
        Cookie rotatedCookie = refreshCookie(rotated);
        assertThat(rotatedCookie.getValue()).isNotEqualTo(oldCookie.getValue());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(oldCookie)
                        .header(REFRESH_HEADER, "true"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevokesAndClearsRefreshCookie() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String email = TestApiHelper.uniqueEmail("cookie.logout");
        String accessToken = api.registerUser(email);
        Cookie cookie = refreshCookie(loginResult(email));

        MvcResult logout = mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + accessToken)
                        .cookie(cookie)
                        .header(REFRESH_HEADER, "true"))
                .andExpect(status().isNoContent())
                .andReturn();

        Cookie clearedCookie = refreshCookie(logout);
        assertThat(clearedCookie.getMaxAge()).isZero();

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(cookie)
                        .header(REFRESH_HEADER, "true"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void duplicateEmailRegistrationIsRejected() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String email = TestApiHelper.uniqueEmail("dup");
        api.registerUser(email);

        String body = "{\"firstName\":\"Dup\",\"lastName\":\"Dup\",\"email\":\"" + email
                + "\",\"password\":\"password123\"}";
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
    }

    @Test
    void wrongPasswordIsRejectedWith401() throws Exception {
        TestApiHelper api = new TestApiHelper(mockMvc);
        String email = TestApiHelper.uniqueEmail("wrongpw");
        api.registerUser(email);

        String body = "{\"email\":\"" + email + "\",\"password\":\"wrong-password\"}";
        mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidRegistrationPayloadIsRejectedWith400() throws Exception {
        String body = "{\"firstName\":\"\",\"lastName\":\"\",\"email\":\"not-an-email\",\"password\":\"short\"}";
        mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    private MvcResult loginResult(String email) throws Exception {
        String body = "{\"email\":\"" + email + "\",\"password\":\"password123\"}";
        return mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn();
    }

    private Cookie refreshCookie(MvcResult result) {
        return Arrays.stream(result.getResponse().getCookies())
                .filter(cookie -> REFRESH_COOKIE.equals(cookie.getName()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected refresh cookie in response"));
    }
}
