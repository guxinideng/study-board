#!/usr/bin/env python3
"""从标准输入读每节的 n\ttitle\tduration\tdone\tdate，按阶段和模块写出 javaweb.md 和 javaweb.json。

done 为 1 表示学完；date 为空表示学完但没有日期。
用法：progress_render.py <modules.json> <输出目录> <今天 YYYY-MM-DD> [每周目标]
"""
import json
import sys
from collections import OrderedDict
from datetime import date, timedelta

mods_file, out_dir, today = sys.argv[1], sys.argv[2], sys.argv[3]
goal = int(sys.argv[4]) if len(sys.argv) > 4 else 10

lessons = {}
for line in sys.stdin:
    p = line.rstrip("\n").split("\t")
    if len(p) < 4 or not p[0].isdigit():
        continue
    d = p[4] if len(p) > 4 and p[4] not in ("", "NULL") else None
    lessons[int(p[0])] = {"n": int(p[0]), "title": p[1], "duration": p[2], "done": p[3] == "1", "date": d}

def secs(t):
    m, s = t.split(":")
    return int(m) * 60 + int(s)

def hours(s):
    return f"{s / 3600:.1f} 小时"

phases = json.load(open(mods_file, encoding="utf-8"))
total = len(lessons)
done = [x for x in lessons.values() if x["done"]]
t = date.fromisoformat(today)
monday = (t - timedelta(days=t.weekday())).isoformat()
week = [x for x in done if x["date"] and monday <= x["date"] <= today]
nxt = next((lessons[n] for n in sorted(lessons) if not lessons[n]["done"]), None)
dated = sorted({x["date"] for x in done if x["date"]})

out = OrderedDict()
out["course"] = "黑马程序员新版 JavaWeb + AI"
out["updated"] = today
out["total"] = total
out["done"] = len(done)
out["weeklyGoal"] = goal
out["thisWeek"] = len(week)
out["next"] = nxt["n"] if nxt else None
out["phases"] = []

md = ["# Javaweb 学习进度", "",
      f"黑马程序员新版 JavaWeb，共 {total} 节。更新于 {today}。", "",
      f"- 已学：{len(done)} / {total}",
      f"- 下一节：{nxt['n']} 节 · {nxt['title']}（{nxt['duration']}）" if nxt else "- 下一节：全部学完",
      f"- 本周：{len(week)} 节，目标 {goal} 节", ""]

md += ["## 按模块", "", "| 阶段 | 模块 | 节 | 已学 | 时长 | 学的日期 |", "| --- | --- | --- | --- | --- | --- |"]
for ph in phases:
    pj = OrderedDict(name=ph["phase"], modules=[])
    for name, a, b in ph["modules"]:
        ls = [lessons[n] for n in range(a, b + 1) if n in lessons]
        dn = [x for x in ls if x["done"]]
        ds = sorted({x["date"] for x in dn if x["date"]})
        span = "" if not ds else (ds[0][5:].replace("-", "/") if ds[0] == ds[-1] else f"{ds[0][5:].replace('-', '/')}–{ds[-1][5:].replace('-', '/')}")
        md.append(f"| {ph['phase']} | {name} | {a}–{b} | {len(dn)}/{len(ls)} | {hours(sum(secs(x['duration']) for x in ls))} | {span} |")
        pj["modules"].append(OrderedDict(name=name, range=[a, b], done=len(dn), count=len(ls),
                                         lessons=[OrderedDict(n=x["n"], title=x["title"], duration=x["duration"],
                                                              done=x["done"], date=x["date"]) for x in ls]))
    out["phases"].append(pj)

md += ["", "## 每天", "", "| 日期 | 学完的节 | 节数 |", "| --- | --- | --- |"]
by_day = OrderedDict()
for d in reversed(dated):
    by_day[d] = sorted(x["n"] for x in done if x["date"] == d)
for d, ns in by_day.items():
    md.append(f"| {d} | {'、'.join(map(str, ns))} | {len(ns)} |")
undated = sorted(x["n"] for x in done if not x["date"])
if undated:
    md.append(f"| 没记日期 | {undated[0]}–{undated[-1]} | {len(undated)} |")
out["days"] = [OrderedDict(date=d, lessons=ns) for d, ns in by_day.items()]

with open(f"{out_dir}/javaweb.md", "w", encoding="utf-8") as f:
    f.write("\n".join(md) + "\n")
with open(f"{out_dir}/javaweb.json", "w", encoding="utf-8") as f:
    json.dump(out, f, ensure_ascii=False, indent=1)
    f.write("\n")
