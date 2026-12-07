package za.co.salon.identity.controller;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import za.co.salon.identity.dto.AuthResponse;
import za.co.salon.identity.dto.LoginRequest;
import za.co.salon.identity.dto.RegisterRequest;
import za.co.salon.identity.service.AuthResult;
import za.co.salon.identity.service.AuthService;
import za.co.salon.identity.service.RefreshCookieService;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final RefreshCookieService refreshCookieService;

    public AuthController(AuthService authService, RefreshCookieService refreshCookieService) {
        this.authService = authService;
        this.refreshCookieService = refreshCookieService;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request,
                                                 HttpServletResponse response) {
        AuthResult result = authService.register(request);
        refreshCookieService.addRefreshCookie(response, result.getRefreshToken());
        return ResponseEntity.status(HttpStatus.CREATED).body(result.toResponse());
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request, HttpServletResponse response) {
        AuthResult result = authService.login(request);
        refreshCookieService.addRefreshCookie(response, result.getRefreshToken());
        return result.toResponse();
    }

    @PostMapping("/refresh")
    public AuthResponse refresh(
            @CookieValue(name = RefreshCookieService.COOKIE_NAME, required = false) String refreshToken,
            @RequestHeader(name = RefreshCookieService.REFRESH_HEADER, required = false) String refreshHeader,
            HttpServletResponse response) {
        requireRefreshRequest(refreshToken, refreshHeader);
        AuthResult result = authService.refresh(refreshToken);
        refreshCookieService.addRefreshCookie(response, result.getRefreshToken());
        return result.toResponse();
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = RefreshCookieService.COOKIE_NAME, required = false) String refreshToken,
            @RequestHeader(name = RefreshCookieService.REFRESH_HEADER, required = false) String refreshHeader,
            HttpServletResponse response) {
        requireRefreshRequest(refreshToken, refreshHeader);
        authService.logout(refreshToken);
        refreshCookieService.clearRefreshCookie(response);
        return ResponseEntity.noContent().build();
    }

    /**
     * SameSite=Strict is the first CSRF layer. Requiring a custom header is the
     * second layer because a cross-site HTML form cannot add it without CORS.
     */
    private void requireRefreshRequest(String refreshToken, String refreshHeader) {
        if (refreshToken == null || refreshToken.isBlank() || !"true".equals(refreshHeader)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid refresh request");
        }
    }
}
