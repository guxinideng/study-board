package com.studyboard.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.studyboard.service.StoreService;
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

    public StoreController(StoreService store) {
        this.store = store;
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

    @PutMapping("/store/{col}/{id}")
    public ResponseEntity<Void> set(@PathVariable String col, @PathVariable String id, @RequestBody JsonNode body) {
        store.set(col, id, body);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/store/{col}/{id}")
    public ResponseEntity<Void> update(@PathVariable String col, @PathVariable String id, @RequestBody JsonNode body) {
        store.update(col, id, body);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/store/{col}/{id}")
    public ResponseEntity<Void> delete(@PathVariable String col, @PathVariable String id) {
        store.delete(col, id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/events/{day}/{id}")
    public ResponseEntity<Void> event(@PathVariable String day, @PathVariable String id, @RequestBody JsonNode body) {
        store.addEvent(day, id, body);
        return ResponseEntity.noContent().build();
    }
}
