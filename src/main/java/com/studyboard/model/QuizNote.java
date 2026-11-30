package com.studyboard.model;

import java.time.LocalDateTime;

/** 某道题的笔记 */
public record QuizNote(String qid, String note, LocalDateTime updatedAt) {
}
