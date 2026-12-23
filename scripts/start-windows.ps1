# 在 Windows PowerShell 中启动完整模式。
# 先安装 Docker Desktop，并启用 WSL2 后端。建议给 Docker 至少 8GB 内存。
$ErrorActionPreference = "Stop"
Set-Location (Join-Path $PSScriptRoot "..\deploy")
if (-not (Test-Path ".env")) {
    Copy-Item ".env.example" ".env"
    Write-Host "已生成 deploy\.env。没有模型 Key 时保持 INFERENCE_BACKEND=mock。"
}
docker compose --env-file .env up -d --build
Write-Host "启动后打开 http://127.0.0.1:8088/"
