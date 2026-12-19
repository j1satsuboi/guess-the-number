#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
source .env
exec java -jar game-server/target/game-server-1.0.0.jar
