<#
.SYNOPSIS
    0-Token 確定性紅旗預掃腳本（供 feature-delivery Skill 於派工 Reviewer 前執行）。
.DESCRIPTION
    掃描與基準分支（預設 master）相比的所有新增程式碼行，快速攔截機械化作弊與 L0 紅線違規，
    避免消耗高階 LLM Token 進行逐行肉眼檢查。
#>
param(
    [string]$Base = "master"
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

# 取得對比基準分支之所有新增差異（涵蓋已提交與未提交變更）
$diffLines = git diff $Base --unified=0 -- . ":(exclude).agents/*" ":(exclude)docs/learning-notes/*" ":(exclude)*.md" ":(exclude)package-lock.json"
if ($LASTEXITCODE -ne 0) {
    Write-Error "git diff 執行失敗，請確認基準分支 '$Base' 存在。"
    exit 2
}

$findings = New-Object System.Collections.Generic.List[string]
$currentFile = ""

function Test-RedFlagLine {
    param([string]$FilePath, [string]$LineContent, [System.Collections.Generic.List[string]]$Findings)

    # 1. 測試與靜態檢查作弊關鍵字
    if ($LineContent -match '(\.skip\s*\(|@Disabled\b|@ts-ignore\b|@ts-expect-error\b|@SuppressWarnings\b|eslint-disable)') {
        $Findings.Add("[CHEAT] ${FilePath}: $($LineContent.Trim())")
    }

    # 2. 記憶體不安全整檔讀取（違反 Stream 串流紅線）
    if ($LineContent -match '\b(readAllBytes|readFileSync)\b') {
        $Findings.Add("[STREAM] ${FilePath}: $($LineContent.Trim())")
    }

    # 3. 物理外鍵禁令（違反 ADR-004，僅掃 .sql）
    if ($FilePath -match '\.sql$' -and $LineContent -match '(?i)\bFOREIGN\s+KEY\b') {
        $Findings.Add("[ADR-004-FK] ${FilePath}: $($LineContent.Trim())")
    }

    # 4. MyBatis XML SQL 字串拼接 ${}（僅掃 mapper xml）
    if ($FilePath -match '\.xml$' -and $LineContent -match '\$\{') {
        $Findings.Add("[SQL-INJECTION] ${FilePath}: $($LineContent.Trim())")
    }

    # 5. 硬編碼密碼字面量初篩（僅掃程式碼檔）
    if ($FilePath -match '\.(java|ts|tsx|js|vue)$' -and $LineContent -match '(?i)(PASSWORD|PASSWD|SECRET)\s*=\s*["''][^"'']{4,}["'']') {
        $Findings.Add("[HARDCODED-SECRET] ${FilePath}: $($LineContent.Trim())")
    }
}

foreach ($line in $diffLines) {
    if ($line -match '^\+\+\+ b/(.+)$') {
        $currentFile = $Matches[1]
        continue
    }
    if (-not $line.StartsWith("+") -or $line.StartsWith("+++")) {
        continue
    }
    Test-RedFlagLine -FilePath $currentFile -LineContent $line.Substring(1) -Findings $findings
}

# 同步掃描尚未 git add 的新程式碼檔（排除文件與 .agents）
$untracked = git ls-files --others --exclude-standard -- . ":(exclude).agents/*" ":(exclude)docs/learning-notes/*" ":(exclude)*.md" ":(exclude)package-lock.json"
foreach ($file in $untracked) {
    if ([string]::IsNullOrWhiteSpace($file) -or -not (Test-Path -LiteralPath $file -PathType Leaf)) {
        continue
    }
    foreach ($contentLine in (Get-Content -LiteralPath $file -Encoding UTF8)) {
        Test-RedFlagLine -FilePath $file -LineContent $contentLine -Findings $findings
    }
}

if ($findings.Count -eq 0) {
    Write-Output "[PASS] 0-Token 紅旗預掃通過（對比基準：$Base，零作弊／零機械紅線命中）。"
    exit 0
} else {
    Write-Output "[FAIL] 0-Token 紅旗預掃命中 $($findings.Count) 項（對比基準：$Base）："
    foreach ($item in $findings) {
        Write-Output "  - $item"
    }
    exit 1
}
