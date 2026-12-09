package com.studyboard.service;

import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 每节的学法和面试题写在网页 static/index.html 的 GUIDE / QS / OLDQ 里。
 * 这里启动时直接从网页里读出来给 AI 用，不另存一份，改网页就跟着变。
 * 读不出来只是 AI 少了这部分资料，不影响打卡。
 */
@Component
public class CourseGuide {
    private static final Logger log = LoggerFactory.getLogger(CourseGuide.class);
    private static final Pattern CODE_LINE = Pattern.compile(";\\s*(//.*)?$");
    private static final Pattern HEADING = Pattern.compile("[：:]\\s*$");
    private static final String[] LEVELS = {"k:重点", "b:要会", "l:了解", "s:只看结论"};

    private final ObjectMapper lenient = JsonMapper.builder()
            .enable(JsonReadFeature.ALLOW_UNQUOTED_FIELD_NAMES)
            .enable(JsonReadFeature.ALLOW_JAVA_COMMENTS)
            .enable(JsonReadFeature.ALLOW_TRAILING_COMMA)
            .build();
    private ObjectNode guide = lenient.createObjectNode();
    private ObjectNode questions = lenient.createObjectNode();
    private ObjectNode oldQuestions = lenient.createObjectNode();

    public CourseGuide() {
        try {
            String page = new ClassPathResource("static/index.html").getContentAsString(StandardCharsets.UTF_8);
            guide = literal(page, "const GUIDE = ");
            questions = literal(page, "const QS = ");
            if (page.contains("Object.assign(QS, ")) questions.setAll(literal(page, "Object.assign(QS, "));
            oldQuestions = literal(page, "const OLDQ = ");
        } catch (Exception e) {
            log.warn("网页里的课程资料没读出来，AI 看不到学法和面试题：{}", e.toString());
        }
    }

    private ObjectNode literal(String page, String marker) throws Exception {
        int at = page.indexOf(marker);
        if (at < 0) throw new IllegalStateException("网页里找不到 " + marker);
        int start = page.indexOf('{', at);
        return (ObjectNode) lenient.readTree(page.substring(start, end(page, start) + 1));
    }

    /** 找和 start 处大括号配对的位置，跳过字符串和注释 */
    private static int end(String s, int start) {
        int depth = 0;
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') {
                for (i++; i < s.length() && s.charAt(i) != '"'; i++) if (s.charAt(i) == '\\') i++;
            } else if (s.startsWith("//", i)) {
                i = s.indexOf('\n', i);
            } else if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return i;
            }
        }
        throw new IllegalStateException("大括号没配对");
    }

    public int guideCount() {
        return guide.size();
    }

    public int questionCount() {
        return questions.size();
    }

    /** 这一节关联的题号 */
    private List<String> questionIds(int n) {
        JsonNode ids = guide.has(String.valueOf(n)) ? guide.get(String.valueOf(n)).path(4) : oldQuestions.path(String.valueOf(n));
        List<String> out = new ArrayList<>();
        ids.forEach(x -> out.add(x.asText()));
        return out;
    }

    /** 题目和参考答法，没有返回 null */
    public ObjectNode question(String id) {
        JsonNode q = questions.get(id);
        return q == null ? null : lenient.createObjectNode().put("id", id).put("question", q.path(0).asText()).put("answer", q.path(1).asText());
    }

    /** 详情页里能打勾的“动手”条目，顺序和网页一致（代码行、冒号结尾的小标题不算） */
    public List<String> handItems(int n) {
        List<String> out = new ArrayList<>();
        for (String line : guide.path(String.valueOf(n)).path(3).asText("").split("\n")) {
            if (line.isEmpty() || CODE_LINE.matcher(line).find() || HEADING.matcher(line).find()) continue;
            out.add(line);
        }
        return out;
    }

    /** 页面上这一节标的倍速：0 只看结论，1 原速，1.5 就是 1.5 倍速；没有这一节的资料返回 null */
    public Double speed(int n) {
        JsonNode r = guide.get(String.valueOf(n));
        return r == null || !r.path(1).isNumber() ? null : r.path(1).asDouble();
    }

    /** 倍速的文字，和页面上一样：看结论 / 原速 / 1.5x */
    public static String speedText(double sp) {
        return sp == 0 ? "看结论" : sp == 1 ? "原速" : (sp == Math.rint(sp) ? String.valueOf((int) sp) : String.valueOf(sp)) + "x";
    }

    /** 按这个倍速看完要多久（分钟，一位小数）；“看结论”按原时长的四分之一算，和页面一致 */
    public static double suggestedMinutes(String duration, double sp) {
        String[] t = duration.split(":");
        double sec = Integer.parseInt(t[0]) * 60 + Integer.parseInt(t[1]);
        return Math.round((sp == 0 ? sec * .25 : sec / sp) / 6.0) / 10.0;
    }

    /** 一节的学法资料 */
    public ObjectNode lesson(int n) {
        ObjectNode o = lenient.createObjectNode();
        JsonNode r = guide.get(String.valueOf(n));
        if (r != null) {
            for (String lv : LEVELS) if (lv.startsWith(r.path(0).asText() + ":")) o.put("level", lv.substring(2));
            if (r.path(1).isNumber()) {
                o.put("speed", r.path(1).asDouble());
                o.put("speedText", speedText(r.path(1).asDouble()));
            }
            o.put("why", r.path(2).asText(""));
            if (!r.path(3).asText("").isEmpty()) o.put("howToPractice", r.path(3).asText());
            if (!r.path(5).asText("").isEmpty()) o.put("extra", r.path(5).asText());
        }
        ArrayNode qs = o.putArray("interviewQuestions");
        questionIds(n).stream().map(this::question).filter(x -> x != null).forEach(qs::add);
        return o;
    }

    /** 这一节的全部文字，搜关键词用 */
    public String searchText(int n) {
        return lesson(n).toString();
    }
}
