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

import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/** 联网搜索：不用 key，读 DuckDuckGo 的网页版结果。只给 AI 在他明确要求搜索时用。 */
@Component
public class WebSearch {
    public record Hit(String title, String url, String snippet) {
    }

    private static final Pattern BLOCK = Pattern.compile("<div class=\"result results_links.*?(?=<div class=\"result results_links|<div class=\"nav-link|\\z)", Pattern.DOTALL);
    private static final Pattern LINK = Pattern.compile("class=\"result__a\" href=\"([^\"]+)\"[^>]*>(.*?)</a>", Pattern.DOTALL);
    private static final Pattern SNIPPET = Pattern.compile("class=\"result__snippet\"[^>]*>(.*?)</a>", Pattern.DOTALL);
    private static final Pattern TAGS = Pattern.compile("<[^>]+>");
    private static final String UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15";

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NORMAL).build();

    public List<Hit> search(String query, int max) throws Exception {
        String url = "https://html.duckduckgo.com/html/?kl=cn-zh&q=" + URLEncoder.encode(query, StandardCharsets.UTF_8);
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
                .header("User-Agent", UA).header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6").GET().build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (res.statusCode() != 200) throw new IllegalStateException("搜索服务返回 " + res.statusCode());
        return parse(res.body(), max);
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
