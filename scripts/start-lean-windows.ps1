# 在 Windows PowerShell 中启动低内存模式。16GB 笔记本建议先用这个。
$ErrorActionPreference = "Stop"
Set-Location (Join-Path $PSScriptRoot "..\deploy")
if (-not (Test-Path ".env")) {
    Copy-Item ".env.example" ".env"
    Write-Host "已生成 deploy\.env。没有模型 Key 时保持 INFERENCE_BACKEND=mock。"
}
docker compose -f docker-compose.lean.yml --env-file .env up -d --build
Write-Host "启动后打开 http://127.0.0.1:8088/"
