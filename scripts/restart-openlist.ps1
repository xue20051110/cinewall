# Restart OpenList and wait until it is ready.
#
# Why: OpenList caches directory listings. Files added directly in Quark are
# invisible over WebDAV until that cache expires; a restart clears it.
#
# Used by the app before scanning (cinewall.scan.refresh-command), or manually:
#   powershell -NoProfile -ExecutionPolicy Bypass -File scripts\restart-openlist.ps1
#
# Note: keep this file ASCII-only. Windows PowerShell 5.1 reads BOM-less files
# as ANSI and mangles Chinese characters, which breaks parsing.

param(
    [string]$Exe = "D:\tools\openlist\openlist.exe",
    [string]$WorkDir = "D:\tools\openlist",
    [int]$Port = 5244,
    [int]$TimeoutSec = 40
)

$ErrorActionPreference = "SilentlyContinue"

if (-not (Test-Path $Exe)) {
    Write-Output "skip: $Exe not found"
    exit 0
}

Get-Process openlist | Stop-Process -Force
Start-Sleep -Seconds 2

Start-Process -FilePath $Exe -ArgumentList "server" -WorkingDirectory $WorkDir -WindowStyle Hidden

$deadline = (Get-Date).AddSeconds($TimeoutSec)
while ((Get-Date) -lt $deadline) {
    $ok = Test-NetConnection -ComputerName 127.0.0.1 -Port $Port -InformationLevel Quiet -WarningAction SilentlyContinue
    if ($ok) {
        Write-Output "ok: OpenList ready on port $Port"
        exit 0
    }
    Start-Sleep -Milliseconds 500
}

Write-Output "warn: OpenList did not start within $TimeoutSec seconds"
exit 0