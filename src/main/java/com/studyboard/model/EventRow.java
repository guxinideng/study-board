package com.studyboard.model;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 一条使用记录 */
public record EventRow(String id, LocalDate evDate, LocalDateTime evTime, String kind, Integer n, String qid, String detail) {
}
