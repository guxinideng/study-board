package com.studyboard.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.studyboard.config.DeepSeekProperties;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Stream;

/**
 * 调 DeepSeek 的对话接口（OpenAI 兼容格式），边生成边往外推。
 * 模型要调用工具时：执行工具、把结果塞回对话、再请求一轮，最多 MAX_ROUNDS 轮。
 */
@Service
public class DeepSeekChat {
    private static final int MAX_ROUNDS = 8;

    /** 往网页推送事件的回调 */
    public interface Sink {
        void text(String delta) throws IOException;

        void tool(String name, String summary, boolean changed) throws IOException;
    }

    /** DeepSeek 那边出错 */
    public static class UpstreamException extends RuntimeException {
        public final int status;

        public UpstreamException(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    private final DeepSeekProperties props;
    private final AiTools tools;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public DeepSeekChat(DeepSeekProperties props, AiTools tools, ObjectMapper json) {
        this.props = props;
        this.tools = tools;
        this.json = json;
    }

    public boolean configured() {
        return props.apiKey() != null && !props.apiKey().isBlank();
    }

    public void run(ArrayNode messages, Sink sink) throws IOException, InterruptedException {
        ArrayNode toolDefs = tools.definitions();
        for (int round = 0; round < MAX_ROUNDS; round++) {
            boolean last = round == MAX_ROUNDS - 1;
            ObjectNode body = json.createObjectNode();
            body.put("model", props.model());
            body.set("messages", messages);
            body.put("stream", true);
            body.put("temperature", 0.7);
            if (!last) body.set("tools", toolDefs); // 最后一轮不给工具，逼它直接回答

            Round r = stream(body, sink);
            if (r.toolCalls.isEmpty()) return;

            // 把模型这一轮的话和它要调用的工具记进对话
            ObjectNode assistant = json.createObjectNode();
            assistant.put("role", "assistant");
            if (r.content.isEmpty()) assistant.putNull("content");
            else assistant.put("content", r.content.toString());
            ArrayNode calls = assistant.putArray("tool_calls");
            for (Call c : r.toolCalls) {
                ObjectNode call = calls.addObject();
                call.put("id", c.id);
                call.put("type", "function");
                call.putObject("function").put("name", c.name.toString()).put("arguments", c.args.toString());
            }
            messages.add(assistant);

            // 执行工具，结果按 tool_call_id 对上
            for (Call c : r.toolCalls) {
                AiTools.Outcome out = tools.run(c.name.toString(), c.args.toString());
                if (out.summary() != null) sink.tool(c.name.toString(), out.summary(), out.changed());
                messages.addObject().put("role", "tool").put("tool_call_id", c.id).put("content", out.forModel());
            }
        }
    }

    /** 不给工具、只要一段文字：压缩记忆和每晚总结用 */
    public String complete(String instruction, String material) throws IOException, InterruptedException {
        ObjectNode body = json.createObjectNode();
        body.put("model", props.model());
        ArrayNode messages = body.putArray("messages");
        messages.addObject().put("role", "system").put("content", instruction);
        messages.addObject().put("role", "user").put("content", material);
        body.put("stream", true);
        body.put("temperature", 0.3);
        body.put("max_tokens", 1500);
        Round r = stream(body, new Sink() {
            public void text(String delta) {
            }

            public void tool(String name, String summary, boolean changed) {
            }
        });
        String out = r.content.toString().trim();
        if (out.isEmpty()) throw new IOException("DeepSeek 没有返回内容");
        return out;
    }

    private static class Call {
        String id = "";
        final StringBuilder name = new StringBuilder();
        final StringBuilder args = new StringBuilder();
    }

    private static class Round {
        final StringBuilder content = new StringBuilder();
        final List<Call> toolCalls = new ArrayList<>();
    }

    private Round stream(ObjectNode body, Sink sink) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(trimSlash(props.baseUrl()) + "/chat/completions"))
                .timeout(Duration.ofMinutes(5))
                .header("Authorization", "Bearer " + props.apiKey())
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                .build();
        HttpResponse<Stream<String>> res = http.send(req, HttpResponse.BodyHandlers.ofLines());
        Round r = new Round();
        try (Stream<String> lines = res.body()) {
            if (res.statusCode() != 200) {
                String err = String.join("\n", lines.limit(20).toList());
                throw new UpstreamException(res.statusCode(), err);
            }
            Iterator<String> it = lines.iterator();
            while (it.hasNext()) {
                String line = it.next();
                if (!line.startsWith("data:")) continue; // 跳过空行和 keep-alive 注释
                String data = line.substring(5).trim();
                if (data.equals("[DONE]")) break;
                JsonNode delta = json.readTree(data).path("choices").path(0).path("delta");
                String text = delta.path("content").asText("");
                if (!text.isEmpty()) {
                    r.content.append(text);
                    sink.text(text);
                }
                for (JsonNode tc : delta.path("tool_calls")) {
                    int i = tc.path("index").asInt(0);
                    while (r.toolCalls.size() <= i) r.toolCalls.add(new Call());
                    Call c = r.toolCalls.get(i);
                    if (tc.hasNonNull("id")) c.id = tc.get("id").asText();
                    c.name.append(tc.path("function").path("name").asText(""));
                    c.args.append(tc.path("function").path("arguments").asText(""));
                }
            }
        }
        return r;
    }

    private static String trimSlash(String s) {
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }
}
