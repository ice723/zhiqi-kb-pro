#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../deploy"
if [[ ! -f .env ]]; then
  cp .env.example .env
  echo "已生成 deploy/.env。没有模型 Key 时保持 INFERENCE_BACKEND=mock。"
fi
docker compose -f docker-compose.lean.yml --env-file .env up -d --build
echo "启动后打开 http://127.0.0.1:8088/"
