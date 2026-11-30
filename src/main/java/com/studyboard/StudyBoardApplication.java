package com.studyboard;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@org.springframework.scheduling.annotation.EnableScheduling
@ConfigurationPropertiesScan
public class StudyBoardApplication {
    public static void main(String[] args) {
        SpringApplication.run(StudyBoardApplication.class, args);
    }

    /**
     * 页面本机缓存（service worker）：打开时先用上次存的页面，后台再看有没有新版本。只管首页，接口一律不碰。
     * 要停用就设 PAGE_CACHE=false：下发的脚本会把缓存清掉并注销自己。
     */
    @org.springframework.web.bind.annotation.RestController
    static class PageCache {
        private final boolean on;

        PageCache(@org.springframework.beans.factory.annotation.Value("${page.cache:${PAGE_CACHE:true}}") boolean on) {
            this.on = on;
        }

        @org.springframework.web.bind.annotation.GetMapping("/sw.js")
        org.springframework.http.ResponseEntity<String> script() {
            return org.springframework.http.ResponseEntity.ok()
                    .header("Content-Type", "text/javascript;charset=UTF-8")
                    .header("Cache-Control", "no-cache")
                    .body(on ? ON : OFF);
        }

        private static final String OFF = """
                self.addEventListener("install", () => self.skipWaiting());
                self.addEventListener("activate", e => e.waitUntil(
                  caches.keys().then(ks => Promise.all(ks.map(k => caches.delete(k)))).then(() => self.registration.unregister())));
                """;

        private static final String ON = """
                const NAME = "board-page-v1";
                // 只有确实是打卡板的页面才存，免得把错误页、拦截页存进去
                async function refresh(cache){
                  const r = await fetch("/", {cache:"no-store"});
                  if (!r.ok || r.redirected) return false;
                  const text = await r.clone().text();
                  if (!text.includes("200 节打卡表")) return false;
                  const old = await cache.match("/"), was = old ? await old.text() : null;
                  if (was === text) return false;
                  await cache.put("/", r);
                  return was !== null;
                }
                async function check(){
                  if (!await refresh(await caches.open(NAME))) return;
                  (await self.clients.matchAll({type:"window", includeUncontrolled:true})).forEach(c => c.postMessage("page-updated"));
                }
                self.addEventListener("install", e => { self.skipWaiting(); e.waitUntil(caches.open(NAME).then(refresh).catch(() => {})); });
                self.addEventListener("activate", e => e.waitUntil(self.clients.claim()));
                self.addEventListener("message", e => { if (e.data === "check") e.waitUntil(check().catch(() => {})); });
                self.addEventListener("fetch", e => {
                  const url = new URL(e.request.url);
                  if (e.request.method !== "GET" || e.request.mode !== "navigate" || url.origin !== location.origin || url.pathname !== "/") return;
                  const hit = caches.open(NAME).then(c => c.match("/"));
                  e.respondWith(hit.then(r => r || fetch(e.request)));
                  e.waitUntil(hit.then(r => r ? check() : caches.open(NAME).then(refresh)).catch(() => {}));
                });
                """;
    }
}
