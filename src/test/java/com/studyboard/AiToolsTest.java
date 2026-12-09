package com.studyboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyboard.model.LessonDone;
import com.studyboard.service.AiTools;
import com.studyboard.service.BoardService;
import com.studyboard.service.CourseGuide;
import com.studyboard.service.StoreService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:aitools;MODE=MySQL;DB_CLOSE_DELAY=-1", "spring.datasource.username=sa",
        "spring.datasource.password=", "board.password=test-password", "board.secret=test-secret-test-secret-test-secret-0123"})
class AiToolsTest {
    @Autowired AiTools tools;
    @Autowired CourseGuide guide;
    @Autowired StoreService store;
    @Autowired BoardService board;
    final ObjectMapper m = new ObjectMapper();

    JsonNode call(String name, String args) throws Exception {
        return m.readTree(tools.run(name, args).forModel());
    }

    /** 网页被改到读不出课程资料时，这里会红 */
    @Test
    void readsCourseDataFromPage() {
        assertTrue(guide.guideCount() >= 120, "GUIDE 条数 " + guide.guideCount());
        assertTrue(guide.questionCount() >= 80, "题目数 " + guide.questionCount());
        assertNotNull(guide.question("c6"));
        assertNotNull(guide.question("o01"));
        assertTrue(guide.lesson(75).path("why").asText().length() > 5);
        assertTrue(guide.lesson(3).path("interviewQuestions").size() > 0);
    }

    @Test
    void everyToolIsDeclaredAndRuns() throws Exception {
        assertEquals(13, tools.definitions().size());
        assertTrue(call("web_search", "{\"query\":\"\"}").has("error"), "搜索词不能为空");
        assertTrue(call("search_lessons", "{\"keyword\":\"JWT\"}").path("total").asInt() > 0);
        // 页面上标的倍速要让 AI 看得到：第 73 节是“了解 · 1.5 倍速”
        JsonNode sp = call("get_lesson", "{\"n\":73}");
        assertEquals(1.5, sp.path("speed").asDouble(), 0.001);
        assertEquals("1.5x", sp.path("speedText").asText());
        assertTrue(sp.path("suggestedMinutes").asDouble() > 0);
        JsonNode row = call("list_lessons", "{\"from\":73,\"to\":73}").get(0);
        assertEquals("1.5x", row.path("speedText").asText());
        assertEquals("了解", row.path("level").asText());
        assertEquals("1.5x", row.path("speedText").asText());
        assertEquals("看结论", CourseGuide.speedText(0));
        assertEquals("原速", CourseGuide.speedText(1));
        assertEquals(10.0, CourseGuide.suggestedMinutes("20:00", 2), 0.001);
        assertEquals(5.0, CourseGuide.suggestedMinutes("20:00", 0), 0.001);
        JsonNode l = call("get_lesson", "{\"n\":75}");
        assertEquals(75, l.path("n").asInt());
        assertTrue(l.path("handItems").size() > 0);

        assertTrue(call("set_hand_item", "{\"n\":75,\"item\":0,\"done\":true}").path("ok").asBoolean());
        assertTrue(call("get_lesson", "{\"n\":75}").path("handItems").get(0).path("done").asBoolean());
        call("set_hand_item", "{\"n\":75,\"item\":0,\"done\":false}");
        assertFalse(call("get_lesson", "{\"n\":75}").path("handItems").get(0).path("done").asBoolean());
        assertTrue(call("set_hand_item", "{\"n\":75,\"item\":99,\"done\":true}").has("error"));
        assertTrue(call("set_hand_item", "{\"n\":75,\"item\":0}").has("error"));

        // 默认追加，不盖掉原笔记
        call("save_note", "{\"qid\":\"c6\",\"text\":\"第一条\"}");
        assertEquals("第一条\n第二条", call("save_note", "{\"qid\":\"c6\",\"text\":\"第二条\"}").path("note").asText());
        assertEquals("第一条\n第二条", call("get_question", "{\"qid\":\"c6\"}").path("note").asText());
        assertTrue(call("save_note", "{\"qid\":\"c6\",\"text\":\"\"}").has("error"), "空追加不能当删除");
        assertEquals("", call("save_note", "{\"qid\":\"c6\",\"text\":\"\",\"mode\":\"replace\"}").path("note").asText());
        assertTrue(call("save_note", "{\"qid\":\"zz999\",\"text\":\"x\"}").has("error"));

        assertTrue(call("mark_quiz_seen", "{}").has("error"), "今天还没出题");
        store.set("quiz", BoardService.today().toString(), m.readTree("{\"id\":\"c6\",\"n\":73,\"q\":\"题\",\"seen\":false}"));
        assertTrue(call("mark_quiz_seen", "{}").path("ok").asBoolean());

        call("mark_lesson_done", "{\"n\":9}");
        JsonNode r = call("get_records", "{}");
        JsonNode today = r.path("lessonsDoneByDay").get(0);
        assertEquals(BoardService.today().toString(), today.path("date").asText());
        assertEquals(today.path("lessons").size(), today.path("count").asInt());
        assertTrue(today.path("lessons").toString().matches(".*\\b9\\b.*"));
        assertEquals(today.path("count").asInt(), r.path("lessonsDoneTotal").asInt());
        String ev = r.path("events").toString();
        assertTrue(ev.contains("check 第9节") && ev.contains("note c6") && ev.contains("hand 第75节"), ev);
        assertTrue(call("get_records", "{\"from\":\"2026-01-01\"}").has("error"));
        call("unmark_lesson", "{\"n\":9}");
        assertTrue(board.listDone().stream().noneMatch(d -> d.n() == 9));
    }

    /** 每天几节由程序数好；超出范围和没有日期的不算 */
    @Test
    void countsLessonsPerDay() {
        LocalDate d = LocalDate.of(2026, 11, 30);
        List<Map<String, Object>> days = BoardService.byDay(List.of(
                new LessonDone(68, d.minusDays(4)), new LessonDone(65, d.minusDays(4)), new LessonDone(67, d.minusDays(4)),
                new LessonDone(66, d.minusDays(4)), new LessonDone(75, d), new LessonDone(1, null), new LessonDone(2, d.minusDays(7))),
                d.minusDays(6), d);
        assertEquals(2, days.size());
        assertEquals("2026-11-30", days.get(0).get("date"));
        assertEquals(4, days.get(1).get("count"));
        assertEquals(List.of(65, 66, 67, 68), days.get(1).get("lessons"));
    }

    @Test
    void aiPageChatIsStored() throws Exception {
        store.set("aichat", "main", m.readTree("{\"turns\":[{\"role\":\"user\",\"content\":\"问\"},{\"role\":\"assistant\",\"content\":\"答\",\"lessons\":[75]}]}"));
        assertEquals(75, store.get("aichat", "main").path("turns").get(1).path("lessons").get(0).asInt());
        store.set("aichat", "main", m.readTree("{\"turns\":[]}"));
        assertEquals(0, store.get("aichat", "main").path("turns").size());
        assertThrows(IllegalArgumentException.class, () -> store.get("aichat", "other"));
    }
}
