package com.studyboard.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** application.yml 里 deepseek.* 的配置 */
@ConfigurationProperties(prefix = "deepseek")
public record DeepSeekProperties(String apiKey, String baseUrl, String model) {
}
