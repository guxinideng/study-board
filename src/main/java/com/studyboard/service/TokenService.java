package com.studyboard.service;

import com.studyboard.config.BoardProperties;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;

/**
 * 登录凭证：内容是过期时间，后面跟一段用 BOARD_SECRET 算出来的签名（HMAC-SHA256）。
 * 别人改不了过期时间，因为改了签名就对不上；服务器也不用存任何会话，重启后照样有效。
 */
@Service
public class TokenService {
    private static final String VERSION = "v1";
    private final BoardProperties props;

    public TokenService(BoardProperties props) {
        this.props = props;
    }

    public String issue() {
        long exp = Instant.now().plusSeconds(maxAgeSeconds()).getEpochSecond();
        String payload = VERSION + "." + exp;
        return payload + "." + sign(payload);
    }

    public boolean isValid(String token) {
        if (token == null) return false;
        String[] parts = token.split("\\.");
        if (parts.length != 3 || !VERSION.equals(parts[0])) return false;
        long exp;
        try {
            exp = Long.parseLong(parts[1]);
        } catch (NumberFormatException e) {
            return false;
        }
        if (Instant.now().getEpochSecond() > exp) return false;
        byte[] expected = sign(parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII);
        byte[] actual = parts[2].getBytes(StandardCharsets.US_ASCII);
        // 定长比较，防止靠比较耗时一点点猜出签名
        return MessageDigest.isEqual(expected, actual);
    }

    /** 密码也用定长比较 */
    public boolean passwordMatches(String input) {
        if (input == null) return false;
        return MessageDigest.isEqual(
                props.password().getBytes(StandardCharsets.UTF_8),
                input.getBytes(StandardCharsets.UTF_8));
    }

    public int maxAgeSeconds() {
        return Math.max(1, props.loginDays()) * 24 * 3600;
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(props.secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] sig = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(sig);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
