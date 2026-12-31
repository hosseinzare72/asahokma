#!/usr/bin/env bash
set -euo pipefail
# usage: bash deployment/restore.sh backups/asa-hokm-YYYYMMDD-HHMMSS.tar.gz
cd "$(dirname "$0")/.."
[ -n "${1:-}" ] || { echo "❌ مسیر فایل بکاپ را بدهید."; exit 1; }
docker compose -f docker-compose.yml down || true
tar xzf "$1"
docker compose -f docker-compose.yml up -d --build
echo "✅ ریستور انجام شد."
