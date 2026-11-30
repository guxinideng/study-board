package com.studyboard.service;

import com.studyboard.mapper.BoardMapper;
import com.studyboard.model.LessonDone;
import com.studyboard.model.LessonRow;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class BoardService {
    public static final int LESSONS = 200;
    public static final int DEFAULT_GOAL = 10;
    private static final ZoneId CN = ZoneId.of("Asia/Shanghai");

    private final BoardMapper mapper;

    public BoardService(BoardMapper mapper) {
        this.mapper = mapper;
    }

    public List<LessonDone> listDone() {
        return mapper.listDone();
    }

    public void markDone(int n, LocalDate date) {
        checkLesson(n);
        if (date != null && date.isAfter(LocalDate.now(CN))) {
            throw new IllegalArgumentException("日期不能晚于今天");
        }
        mapper.upsertDone(n, date);
    }

    public void unmark(int n) {
        checkLesson(n);
        mapper.deleteDone(n);
    }

    public int weeklyGoal() {
        String v = mapper.getSetting("weeklyGoal");
        try {
            return v == null ? DEFAULT_GOAL : Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return DEFAULT_GOAL;
        }
    }

    public void setWeeklyGoal(int goal) {
        if (goal < 1 || goal > 60) {
            throw new IllegalArgumentException("每周目标要在 1 到 60 之间");
        }
        mapper.putSetting("weeklyGoal", String.valueOf(goal));
    }

    public List<LessonRow> listLessons(int from, int to) {
        from = Math.max(1, from);
        to = Math.min(LESSONS, to);
        if (to < from) return List.of();
        return mapper.listLessons(from, to);
    }

    public static LocalDate today() {
        return LocalDate.now(CN);
    }

    /** 给 AI 看的进度摘要 */
    public Map<String, Object> summary() {
        List<LessonDone> done = mapper.listDone();
        Set<Integer> doneSet = done.stream().map(LessonDone::n).collect(Collectors.toSet());
        LocalDate today = today();
        LocalDate monday = today.with(DayOfWeek.MONDAY);

        List<Map<String, Object>> next = new ArrayList<>();
        for (int n = 1; n <= LESSONS && next.size() < 4; n++) {
            if (!doneSet.contains(n)) {
                LessonRow r = mapper.listLessons(n, n).get(0);
                next.add(Map.of("n", n, "title", r.title(), "duration", r.duration()));
            }
        }
        long thisWeek = done.stream().filter(d -> d.doneDate() != null && !d.doneDate().isBefore(monday)).count();

        // 最近 7 天每天学了哪几节
        Map<String, List<Integer>> recent = new TreeMap<>(Comparator.reverseOrder());
        for (LessonDone d : done) {
            if (d.doneDate() != null && d.doneDate().isAfter(today.minusDays(7))) {
                recent.computeIfAbsent(d.doneDate().toString(), k -> new ArrayList<>()).add(d.n());
            }
        }

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("today", today.toString());
        m.put("done", done.size());
        m.put("total", LESSONS);
        m.put("nextLessons", next);
        m.put("doneThisWeek", thisWeek);
        m.put("weeklyGoal", weeklyGoal());
        m.put("last7Days", recent);
        return m;
    }

    private void checkLesson(int n) {
        if (n < 1 || n > LESSONS) {
            throw new IllegalArgumentException("没有第 " + n + " 节");
        }
    }
}
