#!/usr/bin/env bash
# 每晚把 Javaweb 学习进度写成 progress/javaweb.md，推到 study-board 仓库。
# 没变化就不提交。数据库账号读 ~/.my.cnf。
set -euo pipefail

REPO="${REPO:-$HOME/study-board}"
DB="${DB:-study_board}"
FILE="$REPO/progress/javaweb.md"
TODAY="$(TZ=Asia/Shanghai date +%F)"

q() { mysql --defaults-file="$HOME/.my.cnf" --default-character-set=utf8mb4 -N -B "$DB" -e "$1"; }

cd "$REPO"
git pull --rebase -q

TOTAL=$(q "SELECT COUNT(*) FROM lesson")
DONE=$(q "SELECT COUNT(*) FROM lesson_done")
GOAL=$(q "SELECT COALESCE((SELECT v FROM board_setting WHERE k='weeklyGoal'), '10')")
WEEK=$(q "SELECT COUNT(*) FROM lesson_done WHERE done_date >= DATE_SUB('$TODAY', INTERVAL WEEKDAY('$TODAY') DAY) AND done_date <= '$TODAY'")
LAST=$(q "SELECT COALESCE(MAX(done_date), '') FROM lesson_done")
NEXT=$(q "SELECT CONCAT(l.n, ' 节 · ', l.title, '（', l.duration, '）') FROM lesson l LEFT JOIN lesson_done d ON d.n = l.n WHERE d.n IS NULL ORDER BY l.n LIMIT 1")

mkdir -p "$(dirname "$FILE")"
TMP="$(mktemp)"
{
  echo "# Javaweb 学习进度"
  echo
  echo "黑马程序员新版 JavaWeb，共 $TOTAL 节。"
  echo
  echo "- 已学：$DONE / $TOTAL"
  echo "- 下一节：${NEXT:-全部学完}"
  echo "- 本周（截至 $TODAY 这周）：$WEEK 节，目标 $GOAL 节"
  [ -n "$LAST" ] && echo "- 最近一次打卡：$LAST"
  echo
  echo "## 最近 14 天"
  echo
  RECENT=$(q "SELECT done_date, GROUP_CONCAT(n ORDER BY n SEPARATOR '、') FROM lesson_done WHERE done_date >= DATE_SUB('$TODAY', INTERVAL 13 DAY) GROUP BY done_date ORDER BY done_date DESC")
  if [ -z "$RECENT" ]; then
    echo "这两周没有打卡。"
  else
    echo "| 日期 | 学完的节 |"
    echo "| --- | --- |"
    echo "$RECENT" | awk -F'\t' '{ printf "| %s | %s |\n", $1, $2 }'
  fi
  echo
  echo "## 全部"
  echo
  echo "| 节 | 标题 | 时长 | 学完 |"
  echo "| --- | --- | --- | --- |"
  q "SELECT l.n, l.title, l.duration, CASE WHEN d.n IS NULL THEN '' WHEN d.done_date IS NULL THEN '✓' ELSE CONCAT('✓ ', d.done_date) END FROM lesson l LEFT JOIN lesson_done d ON d.n = l.n ORDER BY l.n" \
    | awk -F'\t' '{ gsub(/\|/, "/", $2); printf "| %s | %s | %s | %s |\n", $1, $2, $3, $4 }'
} > "$TMP"
mv "$TMP" "$FILE"

git add "$FILE"
if git diff --cached --quiet; then
  exit 0
fi
git commit -q -m "progress: javaweb $DONE/$TOTAL"
git push -q
