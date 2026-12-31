#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p backups
STAMP=$(date +%Y%m%d-%H%M%S)
tar czf "backups/asa-hokm-$STAMP.tar.gz" data .env 2>/dev/null || tar czf "backups/asa-hokm-$STAMP.tar.gz" data
echo "✅ بکاپ: backups/asa-hokm-$STAMP.tar.gz"
