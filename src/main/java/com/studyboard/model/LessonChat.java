package com.studyboard.model;

import java.time.LocalDateTime;

/** 某节课的 AI 对话，turns 是 JSON 数组 */
public record LessonChat(Integer n, String turns, LocalDateTime updatedAt) {
}
