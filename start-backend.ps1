# NexFlow Backend Startup Script (Windows PowerShell)
param(
    [ValidateSet("dev", "mysql")]
    [string]$Profile = "dev"
)

$ErrorActionPreference = "Stop"

# Auto-locate Java if not on PATH
if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
    $candidates = @(
        "C:\Program Files\Eclipse Adoptium",
        "C:\Program Files\Java",
        "$env:LOCALAPPDATA\Programs\NexFlowTools\ms-jdk21",
        "$env:USERPROFILE\.vscode\extensions"
    )
    foreach ($dir in $candidates) {
        if (Test-Path $dir) {
            $javacExe = Get-ChildItem $dir -Recurse -Filter "javac.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
            if ($javacExe) {
                $env:JAVA_HOME = Split-Path (Split-Path $javacExe.FullName -Parent) -Parent
                $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
                break
            }
        }
    }
}

# Auto-locate Maven if not on PATH
$mvnCmd = "mvn"
if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) {
    $cachedMvn = Get-ChildItem "$env:USERPROFILE\.m2\wrapper\dists" -Recurse -Filter "mvn.cmd" -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($cachedMvn) { $mvnCmd = $cachedMvn.FullName }
}

$env:SPRING_PROFILES_ACTIVE = $Profile
Write-Host "Using JAVA_HOME=$env:JAVA_HOME" -ForegroundColor DarkGray
Write-Host "Starting NexFlow backend (profile=$Profile) on http://localhost:8080 ..." -ForegroundColor Cyan
Set-Location "$PSScriptRoot\backend"
& $mvnCmd spring-boot:run
