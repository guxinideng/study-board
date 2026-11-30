package com.studyboard.model;

import java.time.LocalDate;

/** 一条打卡记录：第几节、哪天学完（之前批量补的为 null） */
public record LessonDone(Integer n, LocalDate doneDate) {
}
