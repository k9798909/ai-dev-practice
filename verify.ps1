<#
.SYNOPSIS
    StaffHub 根目錄統一驗證指令（Windows PowerShell）。
.DESCRIPTION
    依序執行後端與前端完整品質檢查（不自動修改原始碼）：
    - 後端：mvnw verify（編譯、整合/單元測試、打包、spotless:check）
    - 前端：type-check、oxlint、eslint（不加 --fix）、vitest 單元測試、build-only
.EXAMPLE
    .\verify.ps1
    .\verify.ps1 -Scope backend
    .\verify.ps1 -Scope frontend
#>
param(
    [ValidateSet("all", "backend", "frontend")]
    [string]$Scope = "all"
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

$repoRoot = $PSScriptRoot

function Invoke-Step {
    param(
        [string]$Label,
        [string]$WorkingDir,
        [scriptblock]$Command
    )

    Write-Host "==> $Label" -ForegroundColor Cyan
    Push-Location $WorkingDir
    try {
        & $Command
        if ($LASTEXITCODE -ne 0) {
            Write-Host "[FAIL] $Label (exit=$LASTEXITCODE)" -ForegroundColor Red
            exit $LASTEXITCODE
        }
    } finally {
        Pop-Location
    }
    Write-Host "[PASS] $Label" -ForegroundColor Green
}

if ($Scope -in @("all", "backend")) {
    $backendDir = Join-Path $repoRoot "staffhub-backend"
    Invoke-Step "Backend verify (compile, test, package, spotless:check)" $backendDir {
        & .\mvnw.cmd verify -B -ntp
    }
}

if ($Scope -in @("all", "frontend")) {
    $frontendDir = Join-Path $repoRoot "staffhub-frontend"
    Invoke-Step "Frontend type-check" $frontendDir { & npm run type-check }
    Invoke-Step "Frontend oxlint" $frontendDir { & npx oxlint . }
    Invoke-Step "Frontend eslint" $frontendDir { & npx eslint . }
    Invoke-Step "Frontend unit tests" $frontendDir { & npm run test:unit -- --run }
    Invoke-Step "Frontend build" $frontendDir { & npm run build-only }
}

Write-Host "[DONE] All requested verification steps passed." -ForegroundColor Green
