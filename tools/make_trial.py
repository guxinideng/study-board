#!/usr/bin/env python3
"""做一个打卡板试用版：单个网页，双击就能开。数据是写死的一份，只在这一页的内存里改，
不连服务器，刷新就回到原样，不会算进真的进度。
用法：python3 tools/make_trial.py 输出.html"""
import json, pathlib, sys

root = pathlib.Path(__file__).resolve().parent.parent
page = (root / "src/main/resources/static/index.html").read_text(encoding="utf-8")
real = json.loads((root / "progress/javaweb.json").read_text(encoding="utf-8"))
done = {l["n"]: l["date"] for p in real["phases"] for m in p["modules"] for l in m["lessons"] if l["done"]}

shim = """<script>
// 试用版：所有请求都在这儿截住，一个也不发出去
(() => {
  for (const k of Object.keys(localStorage)) if (/^(sync\\.|outbox|cache\\.v1|board)/.test(k)) localStorage.removeItem(k);
  const store = {lessons: new Map(Object.entries(DONE).map(([n, d]) => [n, {n: +n, date: d}])), settings: new Map([["main", {weeklyGoal: GOAL}]])};
  const reply = (body, status = 200) => new Response(body === undefined ? null : JSON.stringify(body), {status, headers: {"Content-Type": "application/json"}});
  window.fetch = async (url, o = {}) => {
    const p = String(url).replace(/^.*?(?=\\/api\\/)/, "").split("?")[0], how = o.method || "GET", m = p.match(/^\\/api\\/store\\/([^/]+)(?:\\/(.+))?$/);
    if (!m) return p === "/api/ai/status" ? reply({}, 503) : reply({});
    const c = store[m[1]] || (store[m[1]] = new Map()), id = m[2] && decodeURIComponent(m[2]);
    if (!id) return reply({docs: [...c].map(([id, data]) => ({id, data}))});
    if (how === "GET") return c.has(id) ? reply(c.get(id)) : reply(null);
    const body = o.body ? JSON.parse(o.body) : {};
    if (how === "DELETE") c.delete(id); else c.set(id, how === "PATCH" ? {...c.get(id), ...body} : body);
    return reply({});
  };
  addEventListener("DOMContentLoaded", () => {
    const b = document.createElement("div");
    b.textContent = "试用版 · 点了不算数，刷新就还原";
    b.style.cssText = "position:fixed;left:12px;bottom:12px;z-index:9999;padding:6px 12px;border-radius:99px;background:#1d6b55;color:#fff;font-size:13px;pointer-events:none";
    document.body.append(b);
  });
})();
</script>
""".replace("DONE", json.dumps(done, ensure_ascii=False)).replace("GOAL", str(real["weeklyGoal"]))

at = page.index("<script")
pathlib.Path(sys.argv[1]).write_text(page[:at] + shim + page[at:], encoding="utf-8")
print("写好了", sys.argv[1], "已打卡", len(done), "节")
