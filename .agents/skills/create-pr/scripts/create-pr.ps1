<#
.SYNOPSIS
    使用本專案 .env 中的單一 Repo Fine-grained PAT（GH_PR_TOKEN），安全推送目前功能分支並建立 GitHub Pull Request。

.DESCRIPTION
    本腳本專為兼顧「AI 自動發 PR」與「隔離個人帳號下其他公司組織權限」設計：
    1. 硬擋 master / main 主分支與未提交工作樹。
    2. 僅在本次執行記憶體中從 .env 載入 GH_PR_TOKEN 至 GH_TOKEN，絕不印出 Token，亦不修改全域 Git/gh 憑證。
    3. 透過 git -c credential.helper= -c "credential.helper=!gh auth git-credential" 執行安全推送。
    4. 呼叫 gh pr create（若同分支已有開啟中的 PR 則更新其標題與內文），嚴禁執行 gh pr merge。
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$Title,

    [Parameter(Mandatory = $true)]
    [string]$BodyFile,

    [string]$Base = "master",

    [switch]$Draft
)

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
$OutputEncoding = [System.Text.UTF8Encoding]::new($false)

# 重新載入最新系統與使用者 PATH，確保未重啟的終端機也能找到 gh 與 git
$env:Path = [System.Environment]::GetEnvironmentVariable("Path", "Machine") + ";" +
    [System.Environment]::GetEnvironmentVariable("Path", "User")

function Get-DotEnvValue {
    param(
        [Parameter(Mandatory = $true)]
        [string]$EnvPath,
        [Parameter(Mandatory = $true)]
        [string]$Key
    )

    if (-not (Test-Path -LiteralPath $EnvPath)) {
        return $null
    }

    foreach ($rawLine in Get-Content -LiteralPath $EnvPath -Encoding UTF8) {
        $line = $rawLine.Trim()
        if ([string]::IsNullOrWhiteSpace($line) -or $line.StartsWith("#")) {
            continue
        }
        $eqIndex = $line.IndexOf("=")
        if ($eqIndex -le 0) {
            continue
        }
        $currentKey = $line.Substring(0, $eqIndex).Trim()
        if ($currentKey -ne $Key) {
            continue
        }
        $value = $line.Substring($eqIndex + 1).Trim()
        if (($value.StartsWith('"') -and $value.EndsWith('"')) -or
            ($value.StartsWith("'") -and $value.EndsWith("'"))) {
            if ($value.Length -ge 2) {
                $value = $value.Substring(1, $value.Length - 2)
            }
        }
        return $value
    }
    return $null
}

$repoRoot = (& git rev-parse --show-toplevel 2>$null)
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($repoRoot)) {
    throw "Unable to locate Git repository root."
}
$repoRoot = $repoRoot.Trim()

$currentBranch = (& git -C $repoRoot branch --show-current 2>$null)
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($currentBranch)) {
    throw "Unable to detect current Git branch (detached HEAD is not supported)."
}
$currentBranch = $currentBranch.Trim()

if ($currentBranch -eq "master" -or $currentBranch -eq "main") {
    throw "Refusing to push or open PR directly from protected branch '$currentBranch'."
}

$dirtyStatus = (& git -C $repoRoot status --porcelain)
if ($LASTEXITCODE -ne 0) {
    throw "Failed to inspect git status."
}
if (-not [string]::IsNullOrWhiteSpace(($dirtyStatus -join ""))) {
    throw "Working tree has uncommitted changes. Please commit or clean up before running create-pr.ps1."
}

if (-not (Test-Path -LiteralPath $BodyFile)) {
    throw "PR body file not found: $BodyFile"
}

$ghCmd = Get-Command gh -ErrorAction SilentlyContinue
if ($null -eq $ghCmd) {
    throw "GitHub CLI (gh) is not installed or not in PATH."
}

$envFile = Join-Path $repoRoot ".env"
$token = Get-DotEnvValue -EnvPath $envFile -Key "GH_PR_TOKEN"
if ([string]::IsNullOrWhiteSpace($token)) {
    throw "GH_PR_TOKEN is missing or blank in '$envFile'. Please configure a single-repo Fine-grained PAT."
}

try {
    # 僅在目前行程記憶體中設定 GH_TOKEN，絕不寫入檔案或全域設定
    $env:GH_TOKEN = $token

    Write-Host "[1/2] Pushing branch '$currentBranch' to origin using isolated single-repo token..."
    & git -C $repoRoot -c credential.helper= -c "credential.helper=!gh auth git-credential" push -u origin $currentBranch
    if ($LASTEXITCODE -ne 0) {
        throw "git push failed for branch '$currentBranch' (exit code: $LASTEXITCODE)."
    }

    Write-Host "[2/2] Checking existing Pull Request for '$currentBranch'..."
    $existingUrl = (& gh pr list --head $currentBranch --state open --json url --jq ".[0].url")
    if ($LASTEXITCODE -ne 0) {
        throw "gh pr list failed (exit code: $LASTEXITCODE)."
    }
    if (-not [string]::IsNullOrWhiteSpace($existingUrl)) {
        $existingUrl = $existingUrl.Trim()
        Write-Host "Open PR already exists. Updating title and body: $existingUrl"
        & gh pr edit $existingUrl --title $Title --body-file $BodyFile
        if ($LASTEXITCODE -ne 0) {
            throw "gh pr edit failed (exit code: $LASTEXITCODE)."
        }
        Write-Host "PR_URL=$existingUrl"
        return
    }

    $createArgs = @(
        "pr", "create",
        "--base", $Base,
        "--head", $currentBranch,
        "--title", $Title,
        "--body-file", $BodyFile
    )
    if ($Draft) {
        $createArgs += "--draft"
    }

    $prUrl = (& gh @createArgs)
    if ($LASTEXITCODE -ne 0) {
        throw "gh pr create failed (exit code: $LASTEXITCODE)."
    }

    $resolvedUrl = ($prUrl | Select-Object -Last 1).Trim()
    Write-Host "PR created successfully (human merge required per L0 rules)."
    Write-Host "PR_URL=$resolvedUrl"
}
finally {
    Remove-Item Env:GH_TOKEN -ErrorAction SilentlyContinue
}
