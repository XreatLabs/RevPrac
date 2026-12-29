#!/usr/bin/env bash
set -euo pipefail
export POSTGRES_PASSWORD="$(openssl rand -hex 24)"
database="$(docker run --rm -d -e POSTGRES_PASSWORD -p 127.0.0.1::5432 postgres:16-alpine)"
trap 'docker stop "$database" >/dev/null' EXIT
POSTGRES_PORT="$(docker port "$database" 5432/tcp | cut -d: -f2)"
export POSTGRES_PORT
node scripts/scenarios/play.mjs
