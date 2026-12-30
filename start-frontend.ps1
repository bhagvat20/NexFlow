# NexFlow Frontend Startup Script (Windows PowerShell)
$ErrorActionPreference = "Stop"

if (-not (Get-Command node -ErrorAction SilentlyContinue)) {
    $portable = "C:\Users\Jolly InfoTech\AppData\Local\Programs\NexFlowTools\node\node-v22.14.0-win-x64"
    if (Test-Path "$portable\node.exe") {
        $env:PATH = "$portable;$env:PATH"
    }
}

Set-Location "$PSScriptRoot\frontend"
if (-not (Test-Path "node_modules")) {
    Write-Host "Installing frontend dependencies..." -ForegroundColor Yellow
    npm install
}
Write-Host "Starting NexFlow frontend on http://localhost:5173 ..." -ForegroundColor Cyan
npm run dev
