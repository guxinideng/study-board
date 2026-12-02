package com.studyboard.service;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyboard.config.DeepSeekProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/**
 * 联网搜索，只给 AI 在他明确要求搜索时用。
 * 几个来源同时搜、合并去重：DuckDuckGo 网页版和谷歌新闻 RSS 不需要 key，是主力；
 * DeepSeek 自己的搜索接口（同一个 key，按次计费）只出少量结果当补充，它出问题不影响别的来源，
 * 也不会让对话用的额度被搜索占着。哪个来源失败了就跳过。
 */
@Component
public class WebSearch {
    public record Hit(String title, String url, String snippet) {
    }

    private static final Pattern BLOCK = Pattern.compile("<div class=\"result results_links.*?(?=<div class=\"result results_links|<div class=\"nav-link|\\z)", Pattern.DOTALL);
    private static final Pattern LINK = Pattern.compile("class=\"result__a\" href=\"([^\"]+)\"[^>]*>(.*?)</a>", Pattern.DOTALL);
    private static final Pattern SNIPPET = Pattern.compile("class=\"result__snippet\"[^>]*>(.*?)</a>", Pattern.DOTALL);
    private static final Pattern TAGS = Pattern.compile("<[^>]+>");
    private static final String UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15";

    private static final Logger log = LoggerFactory.getLogger(WebSearch.class);
    private final DeepSeekProperties ds;
    private final ObjectMapper json;

    public WebSearch(DeepSeekProperties ds, ObjectMapper json) {
        this.ds = ds;
        this.json = json;
    }

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NORMAL).build();

    /** 普通网页搜索：DuckDuckGo 为主，DeepSeek 补几条 */
    public List<Hit> search(String query, int max) throws Exception {
        return merge(max, List.of(() -> duck(query, max), () -> deepSeek(query, 3)));
    }

    /** 新闻：谷歌新闻为主，DuckDuckGo 和 DeepSeek 各补几条 */
    public List<Hit> news(String query, int max) throws Exception {
        return merge(max, List.of(() -> googleNews(query, max), () -> duck(query + " 新闻", 3), () -> deepSeek(query, 3)));
    }

    interface Source {
        List<Hit> get() throws Exception;
    }

    /** 同时发出去，各取所长：按来源轮流取，网址相同的只留一条；全都失败才报错 */
    private List<Hit> merge(int max, List<Source> sources) throws Exception {
        List<java.util.concurrent.CompletableFuture<List<Hit>>> fs = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (Source src : sources)
            fs.add(java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try {
                    return src.get();
                } catch (Exception e) {
                    synchronized (errors) {
                        errors.add(String.valueOf(e.getMessage()));
                    }
                    return List.<Hit>of();
                }
            }));
        List<List<Hit>> lists = new ArrayList<>();
        for (var f : fs) lists.add(f.get(25, java.util.concurrent.TimeUnit.SECONDS));
        List<Hit> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; out.size() < max; i++) {
            boolean any = false;
            for (List<Hit> l : lists) {
                if (i >= l.size()) continue;
                any = true;
                Hit h = l.get(i);
                if (out.size() < max && seen.add(h.url().replaceAll("[#?].*$", "").replaceAll("/+$", ""))) out.add(h);
            }
            if (!any) break;
        }
        if (out.isEmpty() && errors.size() == sources.size()) {
            log.warn("搜索来源全部失败：{}", errors);
            throw new IllegalStateException("所有搜索来源都没连上");
        }
        return out;
    }

    private List<Hit> deepSeek(String query, int max) throws Exception {
        if (ds.apiKey() == null || ds.apiKey().isBlank()) return List.of();
        String base = ds.baseUrl() == null || ds.baseUrl().isBlank() ? "https://api.deepseek.com" : ds.baseUrl().replaceAll("/+$", "");
        String body = json.writeValueAsString(java.util.Map.of("query", query.length() > 128 ? query.substring(0, 128) : query, "count", max));
        HttpRequest req = HttpRequest.newBuilder(URI.create(base + "/v1/tools/search")).timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + ds.apiKey()).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (res.statusCode() != 200) throw new IllegalStateException("返回 " + res.statusCode());
        return parseDeepSeek(json.readTree(res.body()), max);
    }

    static List<Hit> parseDeepSeek(JsonNode root, int max) {
        List<Hit> out = new ArrayList<>();
        for (JsonNode r : root.path("results")) {
            if (out.size() >= max) break;
            String url = r.path("url").asText("");
            if (!url.startsWith("http")) continue;
            String text = r.path("summary").asText("");
            if (text.isBlank()) text = r.path("snippet").asText("");
            String date = r.path("date").asText("");
            String site = r.path("site_name").asText("");
            String head = (site + (date.length() >= 10 ? " " + date.substring(0, 10) : "")).trim();
            out.add(new Hit(clean(r.path("title").asText("")), url, (head.isEmpty() ? "" : head + "：") + clean(text)));
        }
        return out;
    }

    private List<Hit> duck(String query, int max) throws Exception {
        String url = "https://html.duckduckgo.com/html/?kl=cn-zh&q=" + URLEncoder.encode(query, StandardCharsets.UTF_8);
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
                .header("User-Agent", UA).header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6").GET().build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (res.statusCode() != 200) throw new IllegalStateException("搜索服务返回 " + res.statusCode());
        return parse(res.body(), max);
    }

    private static final Pattern ITEM = Pattern.compile("<item>(.*?)</item>", Pattern.DOTALL);
    private static final Pattern ITEM_TITLE = Pattern.compile("<title>(.*?)</title>", Pattern.DOTALL);
    private static final Pattern ITEM_LINK = Pattern.compile("<link>(.*?)</link>", Pattern.DOTALL);
    private static final Pattern ITEM_DATE = Pattern.compile("<pubDate>(.*?)</pubDate>", Pattern.DOTALL);
    private static final Pattern ITEM_SRC = Pattern.compile("<source[^>]*>(.*?)</source>", Pattern.DOTALL);

    /** 谷歌新闻的 RSS：找新闻报道用，不需要 key。摘要位置写“来源 · 日期”。 */
    private List<Hit> googleNews(String query, int max) throws Exception {
        String url = "https://news.google.com/rss/search?hl=zh-CN&gl=CN&ceid=CN:zh-Hans&q=" + URLEncoder.encode(query, StandardCharsets.UTF_8);
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
                .header("User-Agent", UA).GET().build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (res.statusCode() != 200) throw new IllegalStateException("新闻服务返回 " + res.statusCode());
        return parseNews(res.body(), max);
    }

    static List<Hit> parseNews(String xml, int max) {
        List<Hit> out = new ArrayList<>();
        Matcher m = ITEM.matcher(xml);
        while (m.find() && out.size() < max) {
            String it = m.group(1);
            Matcher t = ITEM_TITLE.matcher(it), l = ITEM_LINK.matcher(it);
            if (!t.find() || !l.find()) continue;
            Matcher d = ITEM_DATE.matcher(it), s = ITEM_SRC.matcher(it);
            String src = s.find() ? clean(s.group(1)) : "", date = d.find() ? clean(d.group(1)) : "";
            out.add(new Hit(clean(t.group(1)), clean(l.group(1)), (src + " · " + date).replaceAll("^ · | · $", "")));
        }
        return out;
    }

    static List<Hit> parse(String html, int max) {
        List<Hit> out = new ArrayList<>();
        Matcher b = BLOCK.matcher(html);
        while (b.find() && out.size() < max) {
            String block = b.group();
            Matcher a = LINK.matcher(block);
            if (!a.find()) continue;
            String link = HtmlUtils.htmlUnescape(a.group(1));
            int i = link.indexOf("uddg=");
            if (i >= 0) {   // 跳转链接，取出真正的地址
                String t = link.substring(i + 5);
                int e = t.indexOf('&');
                link = URLDecoder.decode(e >= 0 ? t.substring(0, e) : t, StandardCharsets.UTF_8);
            }
            if (link.startsWith("//")) link = "https:" + link;
            if (!link.startsWith("http")) continue;
            Matcher s = SNIPPET.matcher(block);
            out.add(new Hit(clean(a.group(2)), link, s.find() ? clean(s.group(1)) : ""));
        }
        return out;
    }

    private static String clean(String s) {
        return HtmlUtils.htmlUnescape(TAGS.matcher(s).replaceAll("")).replaceAll("\\s+", " ").trim();
    }
}
