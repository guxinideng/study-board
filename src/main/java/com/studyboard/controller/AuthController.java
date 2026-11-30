package com.studyboard.controller;

import com.studyboard.config.AuthFilter;
import com.studyboard.service.LoginLimiter;
import com.studyboard.service.TokenService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class AuthController {
    private final TokenService tokens;
    private final LoginLimiter limiter;

    public AuthController(TokenService tokens, LoginLimiter limiter) {
        this.tokens = tokens;
        this.limiter = limiter;
    }

    public record LoginBody(String password) {
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, String>> login(@RequestBody LoginBody body, HttpServletRequest req) {
        if (limiter.blocked()) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of("error", "输错太多次，15 分钟后再试"));
        }
        if (!tokens.passwordMatches(body.password())) {
            limiter.recordFailure();
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "密码不对"));
        }
        limiter.reset();
        ResponseCookie cookie = cookie(tokens.issue(), Duration.ofSeconds(tokens.maxAgeSeconds()), req);
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie.toString()).body(Map.of());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest req) {
        ResponseCookie cookie = cookie("", Duration.ZERO, req);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie.toString()).build();
    }

    /** HttpOnly：网页里的脚本读不到这个凭证；走 HTTPS 时再加 Secure，只在加密连接里发送 */
    private static ResponseCookie cookie(String value, Duration maxAge, HttpServletRequest req) {
        return ResponseCookie.from(AuthFilter.COOKIE, value)
                .httpOnly(true)
                .secure(req.isSecure())
                .sameSite("Lax")
                .path("/")
                .maxAge(maxAge)
                .build();
    }
}
