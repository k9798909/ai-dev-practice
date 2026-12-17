<#
.SYNOPSIS
    AI 專用靜音分層驗證腳本（不動專案任何測試設定檔，零影響人類本機 Debug）。
.DESCRIPTION
    依據異動範圍（Scope=auto|backend|frontend|all）執行前後端驗證：
    - 支援開發迭代期「定向跑單一測試」（-BackendTest / -FrontendTest）。
    - 透過 CLI 參數動態降噪（不修改 application-test.yml 或 package.json）。
    - 成功時僅輸出精簡 PASS 摘要（含測試執行數防跑空）；失敗時輸出最後 50 行錯誤細節。
#>
param(
    [ValidateSet("auto", "backend", "frontend", "all")]
    [string]$Scope = "auto",
    [string]$Base = "master",
    [string]$BackendTest = "",
    [string]$FrontendTest = "",
    [switch]$SkipBuild,
    [switch]$WithRedflag
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..\..\..\..")).Path

function Invoke-QuietStep {
    param(
        [string]$Label,
        [string]$WorkingDir,
        [scriptblock]$Command,
        [string]$SummaryPattern = ""
    )

    Push-Location $WorkingDir
    $prevPref = $ErrorActionPreference
    try {
        $ErrorActionPreference = "Continue"
        $rawOutput = & $Command 2>&1 | ForEach-Object { $_.ToString() }
        $exitCode = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prevPref
        Pop-Location
    }

    if ($exitCode -eq 0) {
        $summary = ""
        if (-not [string]::IsNullOrWhiteSpace($SummaryPattern)) {
            $cleanLines = $rawOutput | ForEach-Object { $_ -replace '\x1b\[[0-9;]*m', '' }
            $matched = @($cleanLines | Where-Object { $_ -cmatch $SummaryPattern } | Select-Object -Last 2)
            if ($matched.Count -gt 0) {
                $summary = " | " + (($matched | ForEach-Object { $_.Trim() }) -join " ; ")
            }
        }
        [Console]::WriteLine("[PASS] $Label$summary")
        return $true
    } else {
        [Console]::WriteLine("[FAIL] $Label (exit=$exitCode) — 顯示最後 50 行輸出：")
        $tail = @($rawOutput | Select-Object -Last 50)
        foreach ($line in $tail) {
            [Console]::WriteLine($line)
        }
        return $false
    }
}

# 判定本次要跑哪些端
$runBackend = $false
$runFrontend = $false

if (-not [string]::IsNullOrWhiteSpace($BackendTest)) {
    $runBackend = $true
} elseif (-not [string]::IsNullOrWhiteSpace($FrontendTest)) {
    $runFrontend = $true
} elseif ($Scope -eq "all") {
    $runBackend = $true
    $runFrontend = $true
} elseif ($Scope -eq "backend") {
    $runBackend = $true
} elseif ($Scope -eq "frontend") {
    $runFrontend = $true
} else {
    # Scope = auto：掃描對比基準分支與未追蹤檔，決定受影響端
    Push-Location $repoRoot
    try {
        $changed = @(git diff --name-only $Base) + @(git ls-files --others --exclude-standard)
    } finally {
        Pop-Location
    }
    if ($changed | Where-Object { $_ -like "staffhub-backend/*" }) {
        $runBackend = $true
    }
    if ($changed | Where-Object { $_ -like "staffhub-frontend/*" }) {
        $runFrontend = $true
    }
}

if (-not $runBackend -and -not $runFrontend) {
    Write-Output "[SKIP] 無 staffhub-backend/ 或 staffhub-frontend/ 程式碼異動（對比基準：$Base），略過編譯與測試。"
    exit 0
}

$allPassed = $true

if ($WithRedflag) {
    $redflagScript = Join-Path $PSScriptRoot "scan-redflags.ps1"
    if (Test-Path $redflagScript) {
        $okRedflag = Invoke-QuietStep `
            -Label "0-Token 紅旗預掃" `
            -WorkingDir $repoRoot `
            -Command { & powershell -NoProfile -ExecutionPolicy Bypass -File $redflagScript -Base $Base }
        if (-not $okRedflag) { $allPassed = $false }
    }
}

if ($allPassed -and $runBackend) {
    $backendDir = Join-Path $repoRoot "staffhub-backend"
    if (-not [string]::IsNullOrWhiteSpace($BackendTest)) {
        $ok = Invoke-QuietStep `
            -Label "Backend 定向測試 ($BackendTest)" `
            -WorkingDir $backendDir `
            -SummaryPattern "Tests run:" `
            -Command {
                & .\mvnw.cmd test -B -ntp `
                    "-Dspring.main.banner-mode=off" `
                    "-Dlogging.level.root=WARN" `
                    "-Dtest=$BackendTest"
            }
        if (-not $ok) { $allPassed = $false }
    } else {
        $okFormat = Invoke-QuietStep `
            -Label "Backend spotless:apply" `
            -WorkingDir $backendDir `
            -Command { & .\mvnw.cmd spotless:apply -B -ntp }
        if (-not $okFormat) { $allPassed = $false }

        if ($allPassed) {
            $okVerify = Invoke-QuietStep `
                -Label "Backend 全量 verify" `
                -WorkingDir $backendDir `
                -SummaryPattern "Tests run:" `
                -Command {
                    & .\mvnw.cmd verify -B -ntp `
                        "-Dspring.main.banner-mode=off" `
                        "-Dlogging.level.root=WARN"
                }
            if (-not $okVerify) { $allPassed = $false }
        }
    }
}

if ($allPassed -and $runFrontend) {
    $frontendDir = Join-Path $repoRoot "staffhub-frontend"
    if (-not [string]::IsNullOrWhiteSpace($FrontendTest)) {
        $ok = Invoke-QuietStep `
            -Label "Frontend 定向測試 ($FrontendTest)" `
            -WorkingDir $frontendDir `
            -SummaryPattern "(Test Files|Tests\s+\d+)" `
            -Command { & npx vitest run $FrontendTest --reporter=dot }
        if (-not $ok) { $allPassed = $false }
    } else {
        $okType = Invoke-QuietStep `
            -Label "Frontend type-check" `
            -WorkingDir $frontendDir `
            -Command { & npm run type-check }
        if (-not $okType) { $allPassed = $false }

        if ($allPassed) {
            $okLint = Invoke-QuietStep `
                -Label "Frontend lint" `
                -WorkingDir $frontendDir `
                -Command { & npm run lint }
            if (-not $okLint) { $allPassed = $false }
        }

        if ($allPassed) {
            $okTest = Invoke-QuietStep `
                -Label "Frontend 全量單元測試" `
                -WorkingDir $frontendDir `
                -SummaryPattern "(Test Files|Tests\s+\d+)" `
                -Command { & npm run test:unit -- --run --reporter=dot }
            if (-not $okTest) { $allPassed = $false }
        }

        if ($allPassed -and -not $SkipBuild) {
            $okBuild = Invoke-QuietStep `
                -Label "Frontend build" `
                -WorkingDir $frontendDir `
                -SummaryPattern "built in" `
                -Command { & npm run build }
            if (-not $okBuild) { $allPassed = $false }
        }
    }
}

if ($allPassed) {
    Write-Output "[DONE] 所有靜音驗證項目皆通過。"
    exit 0
} else {
    Write-Output "[ABORT] 驗證失敗，請依上方錯誤修正後先以定向測試驗證。"
    exit 1
}
