# 停止当前 Compose 项目。完整模式和低内存模式的项目名不同，两个都尝试停止。
$ErrorActionPreference = "Continue"
Set-Location (Join-Path $PSScriptRoot "..\deploy")
docker compose --env-file .env down
docker compose -f docker-compose.lean.yml --env-file .env down
