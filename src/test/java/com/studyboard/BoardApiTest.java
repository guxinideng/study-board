package com.studyboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyboard.service.BoardService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BoardApiTest {
    static HttpServer mock;
    static final List<String> mockBodies = new CopyOnWriteArrayList<>();
    static final ObjectMapper M = new ObjectMapper();

    @LocalServerPort
    int port;

    final HttpClient http = HttpClient.newHttpClient();

    @BeforeAll
    static void startMock() throws Exception {
        // 假的 DeepSeek：第一轮要求调用 mark_lesson_done（参数分两段到），第二轮回一句话
        mock = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mock.createContext("/chat/completions", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            mockBodies.add(body);
            String sse;
            if (!body.contains("\"role\":\"tool\"")) {
                sse = "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\",\"content\":\"\"}}]}\n\n"
                        + "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"mark_lesson_done\",\"arguments\":\"{\\\"n\\\":\"}}]}}]}\n\n"
                        + "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"2}\"}}]}}]}\n\n"
                        + "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}]}\n\n"
                        + "data: [DONE]\n\n";
            } else {
                sse = ": keep-alive\n\n"
                        + "data: {\"choices\":[{\"delta\":{\"content\":\"好了，\"}}]}\n\n"
                        + "data: {\"choices\":[{\"delta\":{\"content\":\"第 2 节打上了。\"}}]}\n\n"
                        + "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n"
                        + "data: [DONE]\n\n";
            }
            byte[] b = sse.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "text/event-stream");
            ex.sendResponseHeaders(200, b.length);
            try (OutputStream o = ex.getResponseBody()) {
                o.write(b);
            }
        });
        mock.start();
    }

    @AfterAll
    static void stopMock() {
        mock.stop(0);
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> "jdbc:h2:mem:board;MODE=MySQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=VALUE");
        r.add("spring.datasource.username", () -> "sa");
        r.add("spring.datasource.password", () -> "");
        r.add("board.password", () -> "test-pass-123");
        r.add("board.secret", () -> "0123456789abcdef0123456789abcdef-test");
        r.add("deepseek.api-key", () -> "sk-test");
        r.add("deepseek.base-url", () -> "http://127.0.0.1:" + mock.getAddress().getPort());
    }

    HttpResponse<String> call(String method, String path, String json, String cookie) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
        if (cookie != null) b.header("Cookie", cookie);
        if (json != null) b.header("Content-Type", "application/json");
        b.method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    String login() throws Exception {
        HttpResponse<String> r = call("POST", "/api/login", "{\"password\":\"test-pass-123\"}", null);
        assertEquals(200, r.statusCode());
        String set = r.headers().firstValue("Set-Cookie").orElseThrow();
        assertTrue(set.contains("HttpOnly"));
        return set.split(";")[0];
    }

    @Test
    void pageIsServed() throws Exception {
        HttpResponse<String> r = call("GET", "/", null, null);
        assertEquals(200, r.statusCode());
        assertTrue(r.body().contains("200 节打卡表"));
    }

    @Test
    void apiNeedsLogin() throws Exception {
        assertEquals(401, call("GET", "/api/progress", null, null).statusCode());
        assertEquals(401, call("GET", "/api/progress", null, "board_token=v1.9999999999.forged").statusCode());
        assertEquals(401, call("POST", "/api/login", "{\"password\":\"wrong\"}", null).statusCode());
    }

    @Test
    void markGoalAndProgress() throws Exception {
        String c = login();
        String today = BoardService.today().toString();
        assertEquals(204, call("PUT", "/api/lessons/10", "{\"date\":\"" + today + "\"}", c).statusCode());
        assertEquals(400, call("PUT", "/api/lessons/11", "{\"date\":\"2999-01-01\"}", c).statusCode());
        assertEquals(400, call("PUT", "/api/lessons/201", "{\"date\":\"" + today + "\"}", c).statusCode());
        assertEquals(204, call("PUT", "/api/settings/goal", "{\"weeklyGoal\":15}", c).statusCode());
        assertEquals(400, call("PUT", "/api/settings/goal", "{\"weeklyGoal\":0}", c).statusCode());
        JsonNode p = M.readTree(call("GET", "/api/progress", null, c).body());
        assertEquals(15, p.get("weeklyGoal").asInt());
        boolean found = false;
        for (JsonNode l : p.get("lessons")) if (l.get("n").asInt() == 10 && today.equals(l.get("date").asText())) found = true;
        assertTrue(found, p.toString());
        assertEquals(204, call("DELETE", "/api/lessons/10", null, c).statusCode());
        assertFalse(call("GET", "/api/progress", null, c).body().contains("\"n\":10"));
    }

    @Test
    void aiCanCallTools() throws Exception {
        String c = login();
        String body = "{\"context\":\"第 2 节\",\"messages\":[{\"role\":\"user\",\"content\":\"第 2 节学完了\"}]}";
        HttpResponse<String> r = call("POST", "/api/ai/chat", body, c);
        assertEquals(200, r.statusCode());
        String[] lines = r.body().trim().split("\n");
        StringBuilder text = new StringBuilder();
        boolean tool = false;
        for (String l : lines) {
            JsonNode ev = M.readTree(l);
            switch (ev.get("type").asText()) {
                case "text" -> text.append(ev.get("text").asText());
                case "tool" -> {
                    tool = true;
                    assertEquals("mark_lesson_done", ev.get("name").asText());
                    assertTrue(ev.get("changed").asBoolean());
                }
                case "error" -> fail(l);
                default -> {
                }
            }
        }
        assertTrue(tool);
        assertEquals("好了，第 2 节打上了。", text.toString());
        assertEquals("done", M.readTree(lines[lines.length - 1]).get("type").asText());
        assertTrue(call("GET", "/api/progress", null, c).body().contains("\"n\":2"));

        // 第一轮带了工具定义；第二轮把工具结果按 id 带回去了
        JsonNode first = M.readTree(mockBodies.get(0));
        assertTrue(first.get("tools").size() >= 5);
        assertTrue(first.get("stream").asBoolean());
        JsonNode second = M.readTree(mockBodies.get(1));
        JsonNode msgs = second.get("messages");
        JsonNode last = msgs.get(msgs.size() - 1);
        assertEquals("tool", last.get("role").asText());
        assertEquals("call_1", last.get("tool_call_id").asText());
        assertEquals("call_1", msgs.get(msgs.size() - 2).get("tool_calls").get(0).get("id").asText());
        assertEquals("{\"n\":2}", msgs.get(msgs.size() - 2).get("tool_calls").get(0).get("function").get("arguments").asText());
    }

    @Test
    void storeRoundTrip() throws Exception {
        String c = login();
        String today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).toString();
        // 打卡走同一张表
        assertEquals(204, call("PUT", "/api/store/lessons/30", "{\"n\":30,\"date\":\"" + today + "\"}", c).statusCode());
        assertTrue(call("GET", "/api/store/lessons", null, c).body().contains("\"id\":\"30\""));
        assertTrue(call("GET", "/api/progress", null, c).body().contains("\"n\":30"));
        assertEquals(204, call("DELETE", "/api/store/lessons/30", null, c).statusCode());
        // 周目标
        assertEquals(204, call("PUT", "/api/store/settings/main", "{\"weeklyGoal\":9}", c).statusCode());
        assertTrue(call("GET", "/api/store/settings", null, c).body().contains("\"weeklyGoal\":9"));
        // 每日一题：先记题，再标看过
        assertEquals(204, call("PUT", "/api/store/quiz/" + today, "{\"id\":\"o01\",\"n\":3,\"q\":\"问题\",\"seen\":false}", c).statusCode());
        assertEquals(204, call("PATCH", "/api/store/quiz/" + today, "{\"seen\":true,\"seenAt\":\"2026-11-30T01:00:00Z\"}", c).statusCode());
        JsonNode q = M.readTree(call("GET", "/api/store/quiz", null, c).body()).get("docs").get(0);
        assertEquals("o01", q.get("data").get("id").asText());
        assertTrue(q.get("data").get("seen").asBoolean());
        // 笔记、对话、动手打勾
        assertEquals(204, call("PUT", "/api/store/qnote/o01", "{\"text\":\"记一下\"}", c).statusCode());
        assertTrue(call("GET", "/api/store/qnote", null, c).body().contains("记一下"));
        assertEquals(204, call("PUT", "/api/store/qchat/o01", "{\"turns\":[{\"role\":\"user\",\"content\":\"为什么\"},{\"role\":\"assistant\",\"content\":\"因为\"}]}", c).statusCode());
        assertTrue(call("GET", "/api/store/qchat/o01", null, c).body().contains("因为"));
        assertEquals(404, call("GET", "/api/store/lchat/5", null, c).statusCode());
        assertEquals(204, call("PUT", "/api/store/hands/5", "{\"done\":[0,2]}", c).statusCode());
        assertTrue(call("GET", "/api/store/hands", null, c).body().contains("[0,2]"));
        assertEquals(204, call("PUT", "/api/store/hands/5", "{\"done\":[]}", c).statusCode());
        assertFalse(call("GET", "/api/store/hands", null, c).body().contains("\"id\":\"5\""));
        // 乱填的挡掉
        assertEquals(400, call("PUT", "/api/store/hands/500", "{\"done\":[1]}", c).statusCode());
        assertEquals(400, call("PUT", "/api/store/qnote/BAD!", "{\"text\":\"x\"}", c).statusCode());
        assertEquals(400, call("PUT", "/api/store/nope/1", "{}", c).statusCode());
        // 行为记录
        assertEquals(204, call("POST", "/api/events/" + today + "/abc-1", "{\"t\":\"lesson\",\"at\":\"2026-11-30T01:00:00Z\",\"n\":5}", c).statusCode());
        assertEquals(204, call("POST", "/api/events/" + today + "/abc-1", "{\"t\":\"lesson\",\"at\":\"2026-11-30T01:00:00Z\",\"n\":5}", c).statusCode());
        assertEquals(400, call("POST", "/api/events/" + today + "/abc-2", "{\"t\":\"hack\",\"at\":\"2026-11-30T01:00:00Z\"}", c).statusCode());
        assertEquals(401, call("POST", "/api/events/" + today + "/abc-3", "{\"t\":\"open\"}", null).statusCode());
    }
}
