package com.studyboard.model;

import java.time.LocalDate;

/** 课程目录的一行，带打卡状态 */
public record LessonRow(Integer n, String title, String duration, Boolean done, LocalDate doneDate) {
}
