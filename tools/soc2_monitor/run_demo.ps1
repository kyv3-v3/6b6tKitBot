$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

if (-not $env:SOC2_MONITOR_USER_SALT) {
    $env:SOC2_MONITOR_USER_SALT = "replace-with-random-32-plus-chars"
}
if (-not $env:SOC2_MONITOR_INGEST_TOKEN) {
    $env:SOC2_MONITOR_INGEST_TOKEN = "replace-with-random-32-plus-chars"
}

python run_verification.py

Write-Host ""
Write-Host "Done. Open:"
Write-Host "  tools/soc2_monitor/EVIDENCE_REPORT.md"
