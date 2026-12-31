#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
docker compose -f docker-compose.yml down
echo "🛑 سرور متوقف شد (داده‌ها در ./data حفظ می‌شوند)."
