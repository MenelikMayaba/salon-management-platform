package za.co.salon.identity.service;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;
import za.co.salon.shared.security.JwtService;

import java.time.Duration;

/**
 * Writes the long-lived refresh token only to a narrow-scope HttpOnly cookie.
 * JavaScript cannot read this cookie, and the path prevents it being sent to
 * unrelated API endpoints.
 */
@Service
public class RefreshCookieService {

    public static final String COOKIE_NAME = "sms_refresh_token";
    public static final String REFRESH_HEADER = "X-Refresh-Request";
    private static final String COOKIE_PATH = "/api/v1/auth";

    private final boolean secureCookie;
    private final JwtService jwtService;

    public RefreshCookieService(@Value("${security.refresh-cookie.secure:false}") boolean secureCookie,
                                JwtService jwtService) {
        this.secureCookie = secureCookie;
        this.jwtService = jwtService;
    }

    public void addRefreshCookie(HttpServletResponse response, String refreshToken) {
        ResponseCookie cookie = ResponseCookie.from(COOKIE_NAME, refreshToken)
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite("Strict")
                .path(COOKIE_PATH)
                .maxAge(Duration.ofDays(jwtService.getRefreshTokenDays()))
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    public void clearRefreshCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(COOKIE_NAME, "")
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite("Strict")
                .path(COOKIE_PATH)
                .maxAge(Duration.ZERO)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
