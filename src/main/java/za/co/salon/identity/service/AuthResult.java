package za.co.salon.identity.service;

import za.co.salon.identity.dto.AuthResponse;
import za.co.salon.identity.dto.UserResponse;

/**
 * Internal authentication result. The raw refresh token is intentionally kept
 * out of AuthResponse so controllers can place it only in an HttpOnly cookie.
 */
public class AuthResult {

    private final String accessToken;
    private final String refreshToken;
    private final UserResponse user;

    public AuthResult(String accessToken, String refreshToken, UserResponse user) {
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
        this.user = user;
    }

    public String getRefreshToken() {
        return refreshToken;
    }

    public AuthResponse toResponse() {
        return new AuthResponse(accessToken, user);
    }
}
