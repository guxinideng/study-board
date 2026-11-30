package com.studyboard.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Map;

/**
 * 给 DeepSeek 用的工具：查进度、查课程目录、打卡、取消打卡、改每周目标。
 * 工具的说明写给模型看；模型决定调用哪个，真正执行在这里。
 */
@Component
public class AiTools {
    private final BoardService board;
    private final ObjectMapper json;

    public AiTools(BoardService board, ObjectMapper json) {
        this.board = board;
        this.json = json;
    }

    /** 一次调用的结果：给模型看的内容、给网页显示的一句话、有没有改动数据 */
    public record Outcome(String forModel, String summary, boolean changed) {
    }

    public ArrayNode definitions() {
        ArrayNode tools = json.createArrayNode();
        tools.add(tool("get_progress",
                "查他的学习进度：今天日期、已学几节、接下来没学的 4 节、本周（周一起）学了几节、每周目标、最近 7 天每天学了哪几节。",
                obj()));
        tools.add(tool("list_lessons",
                "按节号范围查课程目录（标题、时长、学没学完、哪天学完），一次最多 30 节。",
                obj().<ObjectNode>set("properties", obj()
                                .<ObjectNode>set("from", intProp("起始节号，1–200"))
                                .set("to", intProp("结束节号，1–200")))
                        .set("required", json.createArrayNode().add("from").add("to"))));
        tools.add(tool("mark_lesson_done",
                "把某一节记为学完，或者改它的学完日期。只在他明确说学完了某节、或要改日期时调用；一次调用一节。",
                obj().<ObjectNode>set("properties", obj()
                                .<ObjectNode>set("n", intProp("第几节，1–200"))
                                .set("date", strProp("学完日期 YYYY-MM-DD，不能晚于今天；不给就算今天")))
                        .set("required", json.createArrayNode().add("n"))));
        tools.add(tool("unmark_lesson",
                "取消某一节的打卡。只在他明确要取消时调用。",
                obj().<ObjectNode>set("properties", obj().set("n", intProp("第几节，1–200")))
                        .set("required", json.createArrayNode().add("n"))));
        tools.add(tool("set_weekly_goal",
                "修改每周要学的节数目标。只在他明确要改目标时调用。",
                obj().<ObjectNode>set("properties", obj().set("goal", intProp("每周节数，1–60")))
                        .set("required", json.createArrayNode().add("goal"))));
        return tools;
    }

    public Outcome run(String name, String argsJson) {
        try {
            JsonNode a = argsJson == null || argsJson.isBlank() ? obj() : json.readTree(argsJson);
            return switch (name) {
                case "get_progress" -> new Outcome(write(board.summary()), "查了进度", false);
                case "list_lessons" -> {
                    int from = a.path("from").asInt(1);
                    int to = Math.min(a.path("to").asInt(from), from + 29);
                    yield new Outcome(write(board.listLessons(from, to)), "查了第 " + from + "–" + to + " 节", false);
                }
                case "mark_lesson_done" -> {
                    int n = a.path("n").asInt(0);
                    LocalDate date = a.hasNonNull("date") && !a.path("date").asText().isBlank()
                            ? LocalDate.parse(a.path("date").asText()) : BoardService.today();
                    board.markDone(n, date);
                    yield new Outcome(write(Map.of("ok", true, "n", n, "date", date.toString())),
                            "第 " + n + " 节记为 " + date.getMonthValue() + " 月 " + date.getDayOfMonth() + " 日学完", true);
                }
                case "unmark_lesson" -> {
                    int n = a.path("n").asInt(0);
                    board.unmark(n);
                    yield new Outcome(write(Map.of("ok", true, "n", n)), "取消了第 " + n + " 节的打卡", true);
                }
                case "set_weekly_goal" -> {
                    int goal = a.path("goal").asInt(0);
                    board.setWeeklyGoal(goal);
                    yield new Outcome(write(Map.of("ok", true, "weeklyGoal", goal)), "每周目标改成 " + goal + " 节", true);
                }
                default -> new Outcome(write(Map.of("error", "没有这个工具：" + name)), null, false);
            };
        } catch (IllegalArgumentException | DateTimeParseException e) {
            // 参数不对：告诉模型原因，让它自己改正或者跟用户说明
            return new Outcome(write(Map.of("error", e.getMessage() == null ? "参数不对" : e.getMessage())), null, false);
        } catch (Exception e) {
            return new Outcome(write(Map.of("error", "参数解析失败")), null, false);
        }
    }

    private ObjectNode tool(String name, String description, ObjectNode params) {
        params.put("type", "object");
        if (!params.has("properties")) params.set("properties", obj());
        ObjectNode fn = obj();
        fn.put("name", name);
        fn.put("description", description);
        fn.set("parameters", params);
        ObjectNode t = obj();
        t.put("type", "function");
        t.set("function", fn);
        return t;
    }

    private ObjectNode obj() {
        return json.createObjectNode();
    }

    private ObjectNode intProp(String desc) {
        return obj().put("type", "integer").put("description", desc);
    }

    private ObjectNode strProp(String desc) {
        return obj().put("type", "string").put("description", desc);
    }

    private String write(Object o) {
        try {
            return json.writeValueAsString(o);
        } catch (Exception e) {
            return "{}";
        }
    }
}
