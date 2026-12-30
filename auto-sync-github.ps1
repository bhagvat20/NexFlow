# NexFlow Automatic GitHub Sync Script
# Watches E:\NexFlow for changes (respecting .gitignore), debounces saves,
# and automatically commits + pushes updates to origin/main.
param(
    [string]$RepoPath = $PSScriptRoot,
    [int]$PollSeconds = 5,
    [int]$DebounceSeconds = 10,
    [string]$Branch = "main"
)

$ErrorActionPreference = "Continue"
$LogFile = Join-Path $RepoPath "auto-sync.log"
$MutexName = "Global\NexFlowGitHubAutoSync"
$CreatedNew = $false
$Mutex = New-Object System.Threading.Mutex($true, $MutexName, [ref]$CreatedNew)

if (-not $CreatedNew) {
    Write-Host "NexFlow auto-sync is already running." -ForegroundColor Yellow
    exit 0
}

function Write-SyncLog {
    param([string]$Message, [string]$Level = "INFO")
    $ts = Get-Date -Format "yyyy-MM-dd HH:mm:ss"
    $line = "[$ts] [$Level] $Message"
    Add-Content -Path $LogFile -Value $line -ErrorAction SilentlyContinue
    switch ($Level) {
        "ERROR" { Write-Host $line -ForegroundColor Red }
        "WARN"  { Write-Host $line -ForegroundColor Yellow }
        "OK"    { Write-Host $line -ForegroundColor Green }
        default { Write-Host $line -ForegroundColor Cyan }
    }
}

function Test-UnpushedCommits {
    $ahead = git rev-list --count "origin/$Branch..HEAD" 2>$null
    if ($LASTEXITCODE -eq 0 -and [int]$ahead -gt 0) {
        return [int]$ahead
    }
    return 0
}

function Invoke-SafePush {
    Write-SyncLog "Pushing to origin/$Branch..."
    $pushOut = git push origin $Branch 2>&1
    if ($LASTEXITCODE -eq 0) {
        Write-SyncLog "GitHub updated successfully ($Branch)." "OK"
        return $true
    }
    Write-SyncLog "Push failed (will retry): $($pushOut -join ' | ')" "WARN"
    return $false
}

try {
    Set-Location $RepoPath
    if (-not (Test-Path (Join-Path $RepoPath ".git"))) {
        Write-SyncLog "Not a git repository: $RepoPath" "ERROR"
        exit 1
    }

    Write-SyncLog "Watching $RepoPath (poll=${PollSeconds}s, debounce=${DebounceSeconds}s, branch=$Branch). Press Ctrl+C to stop."

    $lastSignature = ""
    $lastChangeAt = $null
    $nextRetryAt = [datetime]::MinValue

    while ($true) {
        # Skip while another git operation holds index.lock
        if (Test-Path (Join-Path $RepoPath ".git\index.lock")) {
            Start-Sleep -Seconds $PollSeconds
            continue
        }

        $statusLines = @(git status --porcelain 2>$null)
        if ($LASTEXITCODE -ne 0) {
            Start-Sleep -Seconds $PollSeconds
            continue
        }

        $signature = ($statusLines -join "`n").Trim()

        if ($signature.Length -gt 0) {
            if ($signature -ne $lastSignature) {
                $lastSignature = $signature
                $lastChangeAt = Get-Date
                Write-SyncLog "Detected $($statusLines.Count) changed path(s); waiting ${DebounceSeconds}s for saves to settle..."
            } elseif ($lastChangeAt -and ((Get-Date) - $lastChangeAt).TotalSeconds -ge $DebounceSeconds) {
                # Build concise commit message with up to 3 filenames
                $changedNames = $statusLines | ForEach-Object {
                    if ($_.Length -ge 4) { $_.Substring(3).Trim() }
                } | Where-Object { $_ }

                $summaryNames = ($changedNames | Select-Object -First 3) -join ", "
                if ($changedNames.Count -gt 3) {
                    $summaryNames += " (+$($changedNames.Count - 3) more)"
                }
                $ts = Get-Date -Format "yyyy-MM-dd HH:mm:ss"
                $commitMsg = "Auto-sync: $summaryNames [$ts]"

                git add -A 2>&1 | Out-Null
                git diff --cached --quiet
                if ($LASTEXITCODE -ne 0) {
                    $commitOut = git commit -m $commitMsg 2>&1
                    if ($LASTEXITCODE -eq 0) {
                        Write-SyncLog "Committed: $commitMsg" "OK"
                        $pushed = Invoke-SafePush
                        if (-not $pushed) {
                            $nextRetryAt = (Get-Date).AddSeconds(60)
                        }
                    } else {
                        Write-SyncLog "Commit failed: $($commitOut -join ' | ')" "ERROR"
                    }
                }

                $lastSignature = ""
                $lastChangeAt = $null
            }
        } else {
            $lastSignature = ""
            $lastChangeAt = $null

            # Retry pushing any previous unpushed local commits
            if ((Get-Date) -ge $nextRetryAt) {
                $aheadCount = Test-UnpushedCommits
                if ($aheadCount -gt 0) {
                    Write-SyncLog "Found $aheadCount unpushed commit(s); retrying push..."
                    $pushed = Invoke-SafePush
                    if (-not $pushed) {
                        $nextRetryAt = (Get-Date).AddSeconds(60)
                    }
                }
            }
        }

        Start-Sleep -Seconds $PollSeconds
    }
} finally {
    if ($CreatedNew -and $Mutex) {
        $Mutex.ReleaseMutex()
        $Mutex.Dispose()
    }
}
