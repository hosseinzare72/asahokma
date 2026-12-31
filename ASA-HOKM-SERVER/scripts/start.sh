#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
[ -f .env ] || { echo "❌ .env یافت نشد. ابتدا: cp .env.example .env  و مقادیر واقعی را وارد کنید."; exit 1; }
mkdir -p data
docker compose -f docker-compose.yml up -d --build
echo "✅ سرور اجرا شد. وضعیت: docker compose -f docker-compose.yml ps"
curl -s http://127.0.0.1:4310/health || true
