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
        touch("lessons/" + n);
    }

    public void unmark(int n) {
        checkLesson(n);
        mapper.deleteDone(n);
        touch("lessons/" + n);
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
        touch("settings/main");
    }

    /** 服务器自己做的改动（AI 工具、记忆压缩等）按现在记 */
    public void touch(String item) {
        long now = System.currentTimeMillis();
        mapper.putStamp(item, now, "server", now);
    }

    /**
     * 网页传上来的改动：比已经记下的新才写，旧的返回 false。
     * 各台设备的钟可能不准，所以按“发出时离改动过去了多久”换算成服务器时间；同一台设备直接比它自己记的时间。
     */
    public synchronized boolean writeIfNewer(String item, String device, long changedAt, long sentAt, Runnable write) {
        long at = System.currentTimeMillis() - Math.max(0, sentAt - changedAt);
        BoardMapper.Stamp last = mapper.getStamp(item);
        if (last != null && (device.equals(last.device()) ? changedAt < last.deviceAt() : at < last.changedAt())) {
            return false;
        }
        write.run();
        mapper.putStamp(item, at, device, changedAt);
        return true;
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

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("today", today.toString());
        m.put("done", done.size());
        m.put("total", LESSONS);
        m.put("nextLessons", next);
        m.put("doneThisWeek", thisWeek);
        m.put("weeklyGoal", weeklyGoal());
        m.put("last7Days", byDay(done, today.minusDays(6), today));
        return m;
    }

    /** from 到 to 之间每天学了几节、哪几节，新的在前。节数在这里数好，不让 AI 自己数 */
    public static List<Map<String, Object>> byDay(List<LessonDone> done, LocalDate from, LocalDate to) {
        Map<LocalDate, List<Integer>> days = new TreeMap<>(Comparator.reverseOrder());
        for (LessonDone d : done) {
            if (d.doneDate() != null && !d.doneDate().isBefore(from) && !d.doneDate().isAfter(to)) {
                days.computeIfAbsent(d.doneDate(), k -> new ArrayList<>()).add(d.n());
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        days.forEach((day, ns) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("date", day.toString());
            m.put("count", ns.size());
            m.put("lessons", ns.stream().sorted().toList());
            out.add(m);
        });
        return out;
    }

    private void checkLesson(int n) {
        if (n < 1 || n > LESSONS) {
            throw new IllegalArgumentException("没有第 " + n + " 节");
        }
    }
}
