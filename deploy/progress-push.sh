#!/usr/bin/env bash
# 每晚把 Javaweb 学习进度按模块写成 progress/javaweb.md 和 javaweb.json，推到 study-board 仓库。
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
DONE=$(q "SELECT COUNT(*) FROM lesson_done")
TOTAL=$(q "SELECT COUNT(*) FROM lesson")

git add "$OUT/javaweb.md" "$OUT/javaweb.json"
if git diff --cached --quiet; then
  exit 0
fi
git commit -q -m "progress: javaweb $DONE/$TOTAL"
git push -q
