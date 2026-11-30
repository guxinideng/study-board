package com.studyboard.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.studyboard.service.BoardService;
import com.studyboard.service.StoreService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 网页的数据读写：/api/store/{集合} 列出，/api/store/{集合}/{编号} 读、写、改、删；
 * /api/events/{日期}/{编号} 记一条使用记录。
 */
@RestController
@RequestMapping("/api")
public class StoreController {
    private final StoreService store;

    private final BoardService board;

    public StoreController(StoreService store, BoardService board) {
        this.store = store;
        this.board = board;
    }

    public record Doc(String id, JsonNode data) {
    }

    @GetMapping("/store/{col}")
    public Map<String, List<Doc>> list(@PathVariable String col) {
        List<Doc> docs = new ArrayList<>();
        store.list(col).forEach((id, data) -> docs.add(new Doc(id, data)));
        return Map.of("docs", docs);
    }

    @GetMapping("/store/{col}/{id}")
    public ResponseEntity<JsonNode> get(@PathVariable String col, @PathVariable String id) {
        JsonNode d = store.get(col, id);
        return d == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(d);
    }

    // 网页带着三个头：哪台设备、什么时候改的、什么时候发出的。比服务器上记的旧就回 409，不写
    @PutMapping("/store/{col}/{id}")
    public ResponseEntity<Void> set(@PathVariable String col, @PathVariable String id, @RequestBody JsonNode body,
                                    @RequestHeader HttpHeaders headers) {
        return apply(col, id, headers, () -> store.set(col, id, body));
    }

    @PatchMapping("/store/{col}/{id}")
    public ResponseEntity<Void> update(@PathVariable String col, @PathVariable String id, @RequestBody JsonNode body) {
        store.update(col, id, body);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/store/{col}/{id}")
    public ResponseEntity<Void> delete(@PathVariable String col, @PathVariable String id, @RequestHeader HttpHeaders headers) {
        return apply(col, id, headers, () -> store.delete(col, id));
    }

    private ResponseEntity<Void> apply(String col, String id, HttpHeaders headers, Runnable write) {
        String device = headers.getFirst("X-Device");
        long changedAt = number(headers.getFirst("X-Changed-At")), sentAt = number(headers.getFirst("X-Sent-At"));
        // 每日一题的出题记录不比时间：先到的算数
        if (device == null || !device.matches("[a-z0-9]{6,40}") || changedAt <= 0 || sentAt <= 0 || "quiz".equals(col)) {
            write.run();
        } else if (!board.writeIfNewer(col + "/" + id, device, changedAt, sentAt, write)) {
            return ResponseEntity.status(409).build();
        }
        return ResponseEntity.noContent().build();
    }

    private static long number(String s) {
        return s != null && s.matches("\\d{1,15}") ? Long.parseLong(s) : 0;
    }

    @PostMapping("/events/{day}/{id}")
    public ResponseEntity<Void> event(@PathVariable String day, @PathVariable String id, @RequestBody JsonNode body) {
        store.addEvent(day, id, body);
        return ResponseEntity.noContent().build();
    }
}
