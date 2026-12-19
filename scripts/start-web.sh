#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
source .env
exec java -jar web-server/target/web-server-1.0.0.jar
