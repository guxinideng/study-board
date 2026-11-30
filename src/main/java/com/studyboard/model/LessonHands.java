package com.studyboard.model;

import java.time.LocalDateTime;

/** 某节课“动手”勾上的条目，doneItems 形如 "0,2,3" */
public record LessonHands(Integer n, String doneItems, LocalDateTime updatedAt) {
}
