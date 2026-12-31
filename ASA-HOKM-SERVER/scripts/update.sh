#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
bash ./scripts/backup.sh || true
docker compose -f docker-compose.yml pull || true
docker compose -f docker-compose.yml up -d --build
curl -s http://127.0.0.1:4310/health
echo; echo "✅ به‌روزرسانی انجام شد."
