package com.studyboard.controller;

import com.studyboard.model.LessonDone;
import com.studyboard.service.BoardService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class ProgressController {
    private final BoardService service;

    public ProgressController(BoardService service) {
        this.service = service;
    }

    /** 网页打开时拉一次全部进度 */
    @GetMapping("/progress")
    public Map<String, Object> progress() {
        List<Map<String, Object>> lessons = service.listDone().stream()
                .map(d -> {
                    Map<String, Object> m = new java.util.HashMap<>();
                    m.put("n", d.n());
                    m.put("date", d.doneDate() == null ? null : d.doneDate().toString());
                    return m;
                })
                .toList();
        return Map.of("lessons", lessons, "weeklyGoal", service.weeklyGoal());
    }

    public record MarkBody(LocalDate date) {
    }

    /** 打卡，或者改学完日期 */
    @PutMapping("/lessons/{n}")
    public ResponseEntity<Void> mark(@PathVariable int n, @RequestBody(required = false) MarkBody body) {
        service.markDone(n, body == null ? null : body.date());
        return ResponseEntity.noContent().build();
    }

    /** 取消打卡 */
    @DeleteMapping("/lessons/{n}")
    public ResponseEntity<Void> unmark(@PathVariable int n) {
        service.unmark(n);
        return ResponseEntity.noContent().build();
    }

    public record GoalBody(int weeklyGoal) {
    }

    @PutMapping("/settings/goal")
    public ResponseEntity<Void> setGoal(@RequestBody GoalBody body) {
        service.setWeeklyGoal(body.weeklyGoal());
        return ResponseEntity.noContent().build();
    }
}
