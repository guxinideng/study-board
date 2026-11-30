package com.studyboard.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.studyboard.mapper.StoreMapper;
import com.studyboard.model.*;
import org.springframework.stereotype.Service;

import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;

/**
 * 网页的数据都按“集合/编号”读写（和网页里的写法一一对应），这里把每个集合映射到自己的表：
 * lessons → lesson_done，settings/main → board_setting，quiz → quiz_day，qnote → quiz_note，
 * qchat → quiz_chat，lchat → lesson_chat，hands → lesson_hands。使用记录单独走 addEvent。
 */
@Service
public class StoreService {
    private static final ZoneId CN = ZoneId.of("Asia/Shanghai");
    private static final Pattern QID = Pattern.compile("[a-z]{1,3}\\d{1,3}");
    private static final Pattern EV_ID = Pattern.compile("[A-Za-z0-9_-]{1,40}");
    private static final Set<String> KINDS = Set.of("open", "show", "hide", "lesson", "qpage", "flip", "ask",
            "check", "redate", "uncheck", "hand", "unhand", "note");
    private static final int MAX_TURNS = 40;
    private static final int MAX_CHAT_CHARS = 200_000;
    private static final int MAX_NOTE_CHARS = 20_000;

    private final StoreMapper store;
    private final BoardService board;
    private final ObjectMapper json;

    public StoreService(StoreMapper store, BoardService board, ObjectMapper json) {
        this.store = store;
        this.board = board;
        this.json = json;
    }

    /** 一个集合里的全部文档：{编号: 内容} */
    public Map<String, JsonNode> list(String col) {
        Map<String, JsonNode> out = new LinkedHashMap<>();
        switch (col) {
            case "lessons" -> board.listDone().forEach(d -> {
                ObjectNode o = json.createObjectNode().put("n", d.n());
                if (d.doneDate() == null) o.putNull("date"); else o.put("date", d.doneDate().toString());
                out.put(String.valueOf(d.n()), o);
            });
            case "settings" -> out.put("main", json.createObjectNode().put("weeklyGoal", board.weeklyGoal()));
            case "quiz" -> store.listQuiz().forEach(q -> out.put(q.quizDate().toString(), quizJson(q)));
            case "qnote" -> store.listNotes().forEach(x -> out.put(x.qid(),
                    json.createObjectNode().put("text", x.note()).put("at", iso(x.updatedAt()))));
            case "hands" -> store.listHands().forEach(h -> {
                ObjectNode o = json.createObjectNode();
                ArrayNode a = o.putArray("done");
                for (String s : h.doneItems().split(",")) if (!s.isBlank()) a.add(Integer.parseInt(s.trim()));
                o.put("at", iso(h.updatedAt()));
                out.put(String.valueOf(h.n()), o);
            });
            default -> throw new IllegalArgumentException("不能列出 " + col);
        }
        return out;
    }

    /** 一个文档，没有返回 null */
    public JsonNode get(String col, String id) {
        switch (col) {
            case "qchat" -> {
                QuizChat c = store.getQuizChat(qid(id));
                return c == null ? null : chatJson(c.turns(), c.updatedAt());
            }
            case "lchat" -> {
                LessonChat c = store.getLessonChat(lesson(id));
                return c == null ? null : chatJson(c.turns(), c.updatedAt());
            }
            case "aimem" -> {
                String m = store.getAiMemory(aiId(id));
                return m == null ? null : json.createObjectNode().put("text", m);
            }
            case "aichat" -> {
                String t = store.getAiChatTurns(aiId(id));
                return t == null ? null : chatJson(t, store.getAiChatTime(id));
            }
            default -> {
                return list(col).get(id);
            }
        }
    }

    /** 整个替换 */
    public void set(String col, String id, JsonNode d) {
        doSet(col, id, d);
        board.touch(col + "/" + id);
    }

    private void doSet(String col, String id, JsonNode d) {
        switch (col) {
            case "lessons" -> board.markDone(lesson(id), optDate(d.get("date")));
            case "settings" -> {
                if (!"main".equals(id)) throw new IllegalArgumentException("没有这项设置");
                board.setWeeklyGoal(d.path("weeklyGoal").asInt(0));
            }
            case "quiz" -> store.putQuiz(new QuizDay(date(id), qid(text(d, "id", 16)), lesson(d.path("n").asText()),
                    text(d, "q", 255), d.path("seen").asBoolean(false), optTime(d.get("seenAt"))));
            case "qnote" -> store.putNote(qid(id), text(d, "text", MAX_NOTE_CHARS), now());
            case "qchat" -> store.putQuizChat(qid(id), turns(d), now());
            case "lchat" -> store.putLessonChat(lesson(id), turns(d), now());
            case "aichat" -> store.putAiChat(aiId(id), turns(d), now());
            case "aimem" -> store.putAiMemory(aiId(id), text(d, "text", 2000), now());
            case "hands" -> {
                StringJoiner j = new StringJoiner(",");
                d.path("done").forEach(x -> {
                    if (!x.canConvertToInt() || x.asInt() < 0 || x.asInt() > 99) throw new IllegalArgumentException("动手条目不对");
                    j.add(String.valueOf(x.asInt()));
                });
                if (j.length() == 0) store.deleteHands(lesson(id)); else store.putHands(lesson(id), j.toString(), now());
            }
            default -> throw new IllegalArgumentException("不能写 " + col);
        }
    }

    /** 只改给出的字段；目前只有“翻过答案”会这么改 */
    public void update(String col, String id, JsonNode d) {
        if (!"quiz".equals(col) || !d.has("seen")) throw new IllegalArgumentException("不能这样改 " + col);
        if (store.markQuizSeen(date(id), d.get("seen").asBoolean(), optTime(d.get("seenAt"))) == 0) {
            throw new IllegalArgumentException("那天还没出题");
        }
    }

    public void delete(String col, String id) {
        doDelete(col, id);
        board.touch(col + "/" + id);
    }

    private void doDelete(String col, String id) {
        switch (col) {
            case "lessons" -> board.unmark(lesson(id));
            case "qnote" -> store.deleteNote(qid(id));
            case "hands" -> store.deleteHands(lesson(id));
            default -> throw new IllegalArgumentException("不能删 " + col);
        }
    }

    /** 记一条使用记录。day 是网页那边的日期，id 由网页生成，重发只记一次 */
    public void addEvent(String day, String id, JsonNode d) {
        if (!EV_ID.matcher(id).matches()) throw new IllegalArgumentException("记录编号不对");
        String kind = d.path("t").asText();
        if (!KINDS.contains(kind)) throw new IllegalArgumentException("不认识的动作 " + kind);
        LocalDateTime at = Optional.ofNullable(optTime(d.get("at"))).orElse(LocalDateTime.now(CN));
        Integer n = d.has("n") ? lesson(d.get("n").asText()) : null;
        String qid = d.has("id") ? qid(d.get("id").asText()) : null;
        String key = d.path("key").asText("");
        if (key.startsWith("L")) n = lesson(key.substring(1));
        else if (key.startsWith("Q")) qid = qid(key.substring(1));
        String detail = d.has("text") ? d.get("text").asText() : d.has("date") ? d.get("date").asText() : d.has("k") ? d.get("k").asText() : null;
        if (detail != null && detail.length() > 600) detail = detail.substring(0, 600);
        store.addEvent(new EventRow(id, date(day), at, kind, n, qid, detail));
    }

    // ---- 转换和校验 ----

    private ObjectNode quizJson(QuizDay q) {
        ObjectNode o = json.createObjectNode().put("id", q.qid()).put("n", q.n()).put("q", q.question())
                .put("seen", Boolean.TRUE.equals(q.seen()));
        if (q.seenAt() != null) o.put("seenAt", iso(q.seenAt()));
        return o;
    }

    private ObjectNode chatJson(String turns, LocalDateTime at) {
        ObjectNode o = json.createObjectNode();
        try {
            o.set("turns", json.readTree(turns));
        } catch (JsonProcessingException e) {
            o.putArray("turns");
        }
        return o.put("at", iso(at));
    }

    private String turns(JsonNode d) {
        JsonNode t = d.get("turns");
        if (t == null || !t.isArray()) throw new IllegalArgumentException("对话格式不对");
        ArrayNode keep = json.createArrayNode();
        for (int i = Math.max(0, t.size() - MAX_TURNS); i < t.size(); i++) {
            JsonNode x = t.get(i);
            String role = x.path("role").asText();
            if (!("user".equals(role) || "assistant".equals(role)) || !x.path("content").isTextual()) {
                throw new IllegalArgumentException("对话格式不对");
            }
            ObjectNode o = keep.addObject().put("role", role).put("content", x.get("content").asText());
            if (x.path("show").isTextual()) o.put("show", x.get("show").asText());
            // 这句没发成功（原因），或这是断掉的半截回答：刷新后还能重发、撤销
            if (x.path("fail").isTextual()) {
                String why = x.get("fail").asText();
                o.put("fail", why.length() > 60 ? why.substring(0, 60) : why);
            }
            if (x.path("cut").asBoolean(false)) o.put("cut", true);
            if (x.path("paused").asBoolean(false)) o.put("paused", true);
            if (x.path("at").canConvertToLong()) o.put("at", x.get("at").asLong()); // 这句是什么时候发的
            if (x.path("acts").isArray()) { // AI 这一轮改过什么
                ArrayNode a = o.putArray("acts");
                x.get("acts").forEach(v -> { if (a.size() < 20 && v.isTextual()) a.add(v.asText()); });
            }
            if (x.path("lessons").isArray()) { // 回答里提到的课，网页上显示成小卡片
                ArrayNode a = o.putArray("lessons");
                x.get("lessons").forEach(v -> { if (a.size() < 8) a.add(lesson(v.asText())); });
            }
        }
        String s = keep.toString();
        if (s.length() > MAX_CHAT_CHARS) throw new IllegalArgumentException("对话太长了");
        return s;
    }

    private static String text(JsonNode d, String field, int max) {
        JsonNode v = d.get(field);
        if (v == null || !v.isTextual() || v.asText().length() > max) throw new IllegalArgumentException(field + " 不对");
        return v.asText();
    }

    private static int lesson(String id) {
        try {
            int n = Integer.parseInt(id);
            if (n >= 1 && n <= BoardService.LESSONS) return n;
        } catch (NumberFormatException ignored) {
        }
        throw new IllegalArgumentException("没有第 " + id + " 节");
    }

    private static String aiId(String id) {
        if (!"main".equals(id)) throw new IllegalArgumentException("没有这个对话");
        return id;
    }

    private static String qid(String id) {
        if (id == null || !QID.matcher(id).matches()) throw new IllegalArgumentException("题号不对");
        return id;
    }

    private static LocalDate date(String s) {
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException | NullPointerException e) {
            throw new IllegalArgumentException("日期不对");
        }
    }

    private static LocalDate optDate(JsonNode v) {
        return v == null || v.isNull() ? null : date(v.asText());
    }

    /** 网页传的是 UTC 的 ISO 时间，存北京时间 */
    private static LocalDateTime optTime(JsonNode v) {
        if (v == null || v.isNull() || !v.isTextual()) return null;
        try {
            return LocalDateTime.ofInstant(Instant.parse(v.asText()), CN);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(CN);
    }

    private static String iso(LocalDateTime t) {
        return t == null ? null : t.atZone(CN).toInstant().toString();
    }
}
