#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077
if [[ -f .env ]]; then
    echo ".env already exists (kept)"
    exit 0
fi
printf 'export JWT_SECRET=%s\nexport MATCH_SECRET=%s\n' "$(openssl rand -hex 32)" "$(openssl rand -hex 32)" > .env
echo "Created .env"
