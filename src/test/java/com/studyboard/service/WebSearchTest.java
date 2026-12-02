package com.studyboard.service;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

class WebSearchTest {
    @Test
    void 解析结果页() {
        String html = "<div class=\"result results_links results_links_deep web-result \"><h2><a rel=\"nofollow\" class=\"result__a\" href=\"//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fa%3Fx%3D1&amp;rut=abc\">Java &amp; <b>招聘</b></a></h2>"
                + "<a class=\"result__snippet\" href=\"x\">摘要 <b>内容</b>&#x27;s</a></div>"
                + "<div class=\"result results_links\"><a class=\"result__a\" href=\"https://b.com/\">第二条</a></div><div class=\"nav-link\">";
        List<WebSearch.Hit> hits = WebSearch.parse(html, 6);
        assertEquals(2, hits.size());
        assertEquals("Java & 招聘", hits.get(0).title());
        assertEquals("https://example.com/a?x=1", hits.get(0).url());
        assertEquals("摘要 内容's", hits.get(0).snippet());
        assertEquals("https://b.com/", hits.get(1).url());
        assertEquals("", hits.get(1).snippet());
    }

    @Test
    void 解析DeepSeek搜索结果() throws Exception {
        String j = "{\"results\":[{\"title\":\"标题\",\"url\":\"https://a.com/x\",\"snippet\":\"短\",\"summary\":\"长摘要\",\"site_name\":\"某站\",\"date\":\"2026-04-01T16:00:00+00:00\"},"
                + "{\"title\":\"无日期\",\"url\":\"https://b.com\",\"snippet\":\"只有短的\",\"summary\":\"\",\"site_name\":null,\"date\":null},{\"title\":\"坏链接\",\"url\":\"javascript:1\"}]}";
        List<WebSearch.Hit> hits = WebSearch.parseDeepSeek(new com.fasterxml.jackson.databind.ObjectMapper().readTree(j), 6);
        assertEquals(2, hits.size());
        assertEquals("某站 2026-04-01：长摘要", hits.get(0).snippet());
        assertEquals("只有短的", hits.get(1).snippet());
    }

    @Test
    void 解析新闻() {
        String xml = "<rss><channel><item><title>标题 &amp; 一 - 腾讯云</title><link>https://news.google.com/rss/articles/abc</link><pubDate>Wed, 22 Apr 2026 07:00:00 GMT</pubDate><source url=\"https://x\">腾讯云</source></item>"
                + "<item><title>二</title><link>https://news.google.com/rss/articles/def</link></item></channel></rss>";
        List<WebSearch.Hit> hits = WebSearch.parseNews(xml, 8);
        assertEquals(2, hits.size());
        assertEquals("标题 & 一 - 腾讯云", hits.get(0).title());
        assertEquals("腾讯云 · Wed, 22 Apr 2026 07:00:00 GMT", hits.get(0).snippet());
        assertEquals("", hits.get(1).snippet());
    }

    @Test
    void 真实页面样本() throws Exception {
        Path p = Path.of("/tmp/ddg-sample.html");
        if (!Files.exists(p)) return;
        List<WebSearch.Hit> hits = WebSearch.parse(Files.readString(p), 6);
        assertEquals(6, hits.size());
        hits.forEach(h -> assertTrue(h.url().startsWith("http") && !h.title().isEmpty()));
    }
}
