package com.studyboard.model;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 某天的每日一题 */
public record QuizDay(LocalDate quizDate, String qid, Integer n, String question, Boolean seen, LocalDateTime seenAt) {
}
