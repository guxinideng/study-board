package com.studyboard.model;

import java.time.LocalDateTime;

/** 某道题的 AI 对话，turns 是 JSON 数组 */
public record QuizChat(String qid, String turns, LocalDateTime updatedAt) {
}
