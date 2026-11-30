#!/usr/bin/env bash
# 每晚把 Javaweb 学习进度按模块写成 progress/javaweb.md 和 javaweb.json，
# 再把昨天和今天各汇总成一页 progress/daily/<日期>.md，推到 study-board 仓库。
# 需要 python3。
# 没变化就不提交。数据库账号读 ~/.my.cnf。
set -euo pipefail

REPO="${REPO:-$HOME/study-board}"
DB="${DB:-study_board}"
TODAY="$(TZ=Asia/Shanghai date +%F)"

q() { mysql --defaults-file="$HOME/.my.cnf" --default-character-set=utf8mb4 -N -B "$DB" -e "$1"; }

cd "$REPO"
git pull --rebase -q

GOAL=$(q "SELECT COALESCE((SELECT v FROM board_setting WHERE k='weeklyGoal'), '10')")
OUT="$REPO/progress"
mkdir -p "$OUT"
q "SELECT l.n, l.title, l.duration, IF(d.n IS NULL, 0, 1), COALESCE(d.done_date, '') FROM lesson l LEFT JOIN lesson_done d ON d.n = l.n ORDER BY l.n" \
  | python3 "$REPO/deploy/progress_render.py" "$REPO/deploy/modules.json" "$OUT" "$TODAY" "$GOAL"

# 每日汇总：昨天也重写一遍，补上 22 点以后的记录
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
q "SELECT n, title FROM lesson ORDER BY n" > "$TMP/title.tsv"
for D in "$(TZ=Asia/Shanghai date -d yesterday +%F)" "$TODAY"; do
  q "SELECT d.n, l.title FROM lesson_done d JOIN lesson l ON l.n = d.n WHERE d.done_date = '$D' ORDER BY d.n" > "$TMP/done.tsv"
  q "SELECT qid, n, HEX(question), seen FROM quiz_day WHERE quiz_date = '$D'" > "$TMP/quiz.tsv"
  q "SELECT DATE_FORMAT(ev_time, '%H:%i'), kind, COALESCE(n, ''), COALESCE(qid, ''), HEX(COALESCE(detail, '')) FROM event_log WHERE ev_date = '$D' ORDER BY ev_time, id" > "$TMP/ev.tsv"
  q "SELECT 'L', n, HEX(turns) FROM lesson_chat WHERE DATE(updated_at) = '$D' UNION ALL SELECT 'Q', qid, HEX(turns) FROM quiz_chat WHERE DATE(updated_at) = '$D' UNION ALL SELECT 'A', id, HEX(turns) FROM ai_chat WHERE DATE(updated_at) = '$D'" > "$TMP/chat.tsv"
  q "SELECT qid, HEX(note) FROM quiz_note WHERE DATE(updated_at) = '$D' ORDER BY qid" > "$TMP/note.tsv"
  python3 "$REPO/deploy/daily_render.py" "$D" "$TMP" "$OUT/daily/$D.md"
  # AI 每晚总结（服务 18:55 写进库里；当天没问过 AI 就没有）
  SUM=$(q "SELECT HEX(summary) FROM ai_daily WHERE summary_date = '$D'")
  if [ -n "$SUM" ] && [ -f "$OUT/daily/$D.md" ]; then
    printf '%s' "$SUM" | python3 -c 'import sys; print("\n## AI 今日总结\n\n" + bytes.fromhex(sys.stdin.read()).decode("utf-8", "replace"))' >> "$OUT/daily/$D.md"
  fi
done

DONE=$(q "SELECT COUNT(*) FROM lesson_done")
TOTAL=$(q "SELECT COUNT(*) FROM lesson")

git add "$OUT/javaweb.md" "$OUT/javaweb.json"
[ -d "$OUT/daily" ] && git add "$OUT/daily"
if git diff --cached --quiet; then
  exit 0
fi
git commit -q -m "progress: javaweb $DONE/$TOTAL"
git push -q
