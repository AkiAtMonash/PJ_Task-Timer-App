#!/usr/bin/env bash
# 褒美パックの見本から、画像と画像データ（back.jpg, cov/, pk/, sets/）だけを
# app/src/main/assets/pack/ へコピーする。index.html と data.js は git 管理なので上書きしない。
set -euo pipefail

SRC="${1:-$HOME/dev/knowledge-base/PJ_task-timer-app/06_large/褒美パック見本/dist}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DST="${2:-$ROOT/app/src/main/assets/pack}"

if [ ! -d "$SRC" ]; then
  echo "見本の場所が見つかりません: $SRC" >&2
  exit 1
fi

mkdir -p "$DST"
rsync -a --exclude 'index.html' --exclude 'data.js' "$SRC"/ "$DST"/
echo "コピーしました: $SRC -> $DST"
