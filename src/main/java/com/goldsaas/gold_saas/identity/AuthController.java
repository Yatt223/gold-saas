package com.goldsaas.gold_saas.identity;

import com.goldsaas.gold_saas.security.AuthUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private static final String COOKIE = "refresh_token";

    private final AuthService auth;
    private final boolean cookieSecure;

    public AuthController(AuthService auth, @Value("${app.auth.cookie-secure:true}") boolean cookieSecure) {
        this.auth = auth;
        this.cookieSecure = cookieSecure;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest http, HttpServletResponse res) {
        return respond(auth.login(req.email(), req.password(), ClientInfo.of(http)), res);
    }

    @PostMapping("/refresh")
    public LoginResponse refresh(@CookieValue(name = COOKIE, required = false) String raw,
                                 HttpServletRequest http, HttpServletResponse res) {
        try {
            return respond(auth.refresh(raw, ClientInfo.of(http)), res);
        } catch (ResponseStatusException e) {
            writeCookie(res, "", Duration.ZERO);        // le navigateur oublie le jeton devenu inutile
            throw e;
        }
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@CookieValue(name = COOKIE, required = false) String raw, HttpServletResponse res) {
        auth.logout(raw);
        writeCookie(res, "", Duration.ZERO);
    }

    @PostMapping("/change-password")
    public LoginResponse changePassword(@AuthenticationPrincipal AuthUser me,
                                        @Valid @RequestBody ChangePasswordRequest req,
                                        HttpServletRequest http, HttpServletResponse res) {
        return respond(auth.changePassword(me.userId(), req.currentPassword(), req.newPassword(),
                ClientInfo.of(http)), res);
    }

    private LoginResponse respond(AuthService.Session s, HttpServletResponse res) {
        writeCookie(res, s.refreshToken(), Duration.between(Instant.now(), s.refreshExpiresAt()));
        return new LoginResponse(s.accessToken(), s.mustChangePassword(), s.expiresInSeconds());
    }

    /** HttpOnly : illisible par JavaScript. Strict : jamais envoyé par un site tiers. Limité aux routes d'authentification. */
    private void writeCookie(HttpServletResponse res, String value, Duration maxAge) {
        ResponseCookie cookie = ResponseCookie.from(COOKIE, value)
                .httpOnly(true).secure(cookieSecure).sameSite("Strict")
                .path("/api/v1/auth").maxAge(maxAge).build();
        res.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}