package com.studyboard.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** application.yml 里 board.* 的配置 */
@ConfigurationProperties(prefix = "board")
public record BoardProperties(String password, String secret, int loginDays) {
}
