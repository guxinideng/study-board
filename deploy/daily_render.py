#!/usr/bin/env python3
"""把某一天的打卡、每日一题、点开的页面、问 AI 的对话和笔记写成 progress/daily/<日期>.md。

用法：daily_render.py <日期 YYYY-MM-DD> <数据目录> <输出文件>
数据目录里是 progress-push.sh 导出的几张表（制表符分隔，长文本用十六进制）：
  done.tsv   n  标题
  quiz.tsv   qid  n  题目(hex)  看没看
  ev.tsv     时:分  类型  n  qid  内容(hex)
  chat.tsv   L/Q  编号  对话(hex)
  note.tsv   qid  笔记(hex)
  title.tsv  n  标题
这一天什么都没有就不写文件。
"""
import json
import os
import sys
from collections import Counter, OrderedDict

day, src, out = sys.argv[1], sys.argv[2], sys.argv[3]

def rows(name):
    p = os.path.join(src, name)
    if not os.path.exists(p):
        return []
    with open(p, encoding="utf-8") as f:
        return [l.rstrip("\n").split("\t") for l in f if l.strip()]

def unhex(h):
    return bytes.fromhex(h).decode("utf-8", "replace") if h and h != "NULL" else ""

def one_line(s, cap):
    s = " ".join(s.split())
    return s if len(s) <= cap else s[:cap] + "…"

titles = {int(r[0]): r[1] for r in rows("title.tsv") if r and r[0].isdigit()}
def lesson(n):
    n = int(n)
    return f"第 {n} 节 {titles.get(n, '')}".rstrip()

done = rows("done.tsv")
quiz = rows("quiz.tsv")
ev = rows("ev.tsv")
chats = rows("chat.tsv")
notes = rows("note.tsv")

if not (done or quiz or ev or chats or notes):
    sys.exit(0)

opens = sum(1 for e in ev if e[1] == "open")
shows = sum(1 for e in ev if e[1] == "show")
seen_lessons = Counter(int(e[2]) for e in ev if e[1] == "lesson" and e[2].isdigit())
seen_q = Counter(e[3] for e in ev if e[1] == "qpage" and e[3])
flips = sum(1 for e in ev if e[1] == "flip")
hands = [e for e in ev if e[1] == "hand" and e[2].isdigit()]
asks = [e for e in ev if e[1] == "ask"]
first = ev[0][0] if ev else ""
last = ev[-1][0] if ev else ""

L = [f"# {day}", ""]
L.append(f"学完 {len(done)} 节，问了 AI {len(asks)} 次" + (f"，在线 {first}–{last}" if ev else "") + "。")
L.append("")

if done:
    L.append("## 学完")
    L += [f"- {lesson(r[0])}" for r in done]
    L.append("")

if quiz:
    q = quiz[0]
    L.append("## 每日一题")
    L.append(f"- {q[0]}（{lesson(q[1])}）{unhex(q[2])}")
    L.append(f"- {'翻了答案' if q[3] == '1' else '没翻答案'}" + (f"，翻了 {flips} 次" if flips > 1 else ""))
    L.append("")

if ev:
    L.append("## 看了什么")
    L.append(f"- 打开 {opens} 次" + (f"，切回来 {shows} 次" if shows else ""))
    if seen_lessons:
        L.append("- 课程详情：" + "，".join(f"{lesson(n)}" + (f" ×{k}" if k > 1 else "") for n, k in sorted(seen_lessons.items())))
    if seen_q:
        L.append("- 题目页：" + "，".join(q + (f" ×{k}" if k > 1 else "") for q, k in sorted(seen_q.items())))
    if hands:
        by = OrderedDict()
        for e in hands:
            by.setdefault(int(e[2]), 0)
            by[int(e[2])] += 1
        L.append("- 动手打勾：" + "，".join(f"{lesson(n)} {k} 项" for n, k in by.items()))
    L.append("")

if asks:
    L.append("## 问 AI")
    for e in asks:
        where = lesson(e[2]) if e[2].isdigit() else (e[3] or "")
        L.append(f"- {e[0]} {where}：{one_line(unhex(e[4]), 200)}")
    L.append("")

parsed = []
for r in chats:
    try:
        parsed.append((r[0], r[1], json.loads(unhex(r[2]))))
    except (ValueError, IndexError):
        pass
if parsed:
    L.append("## 当天动过的对话")
    for kind, key, turns in parsed:
        L.append(f"### {lesson(key) if kind == 'L' else 'AI 页' if kind == 'A' else '题 ' + key}")
        for t in turns:
            who = "我" if t.get("role") == "user" else "AI"
            L.append(f"- **{who}**：{one_line(str(t.get('content', '')), 300 if who == 'AI' else 600)}")
        L.append("")

if notes:
    L.append("## 笔记")
    for r in notes:
        L.append(f"- {r[0]}：{one_line(unhex(r[1]), 600)}")
    L.append("")

if ev:
    L.append("## 时间线")
    names = {"open": "打开", "show": "切回", "hide": "切走", "lesson": "看课", "qpage": "看题", "flip": "翻答案",
             "ask": "问 AI", "check": "打卡", "redate": "改日期", "uncheck": "取消打卡", "hand": "打勾", "unhand": "取消打勾", "note": "记笔记"}
    for e in ev:
        if e[1] in ("show", "hide"):
            continue
        what = names.get(e[1], e[1])
        tail = lesson(e[2]) if e[2].isdigit() else e[3]
        L.append(f"- {e[0]} {what} {tail}".rstrip())
    L.append("")

os.makedirs(os.path.dirname(out), exist_ok=True)
with open(out, "w", encoding="utf-8") as f:
    f.write("\n".join(L).rstrip() + "\n")
