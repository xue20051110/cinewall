# Bring a window to the foreground once (no always-on-top).
# Usage: powershell -NoProfile -ExecutionPolicy Bypass -File focus-window.ps1 -ProcessId 1234
# Keep this file ASCII-only: Windows PowerShell 5.1 reads BOM-less UTF-8 as ANSI.

param(
    [Parameter(Mandatory = $true)][int]$ProcessId,
    [int]$TimeoutSec = 10
)

$ErrorActionPreference = "SilentlyContinue"

$sig = @"
using System;
using System.Runtime.InteropServices;
public class CinewallFocus {
    [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr hWnd);
    [DllImport("user32.dll")] public static extern bool BringWindowToTop(IntPtr hWnd);
    [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);
    [DllImport("user32.dll")] public static extern bool IsIconic(IntPtr hWnd);
}
"@

try { Add-Type -TypeDefinition $sig -ErrorAction Stop } catch { }

$deadline = (Get-Date).AddSeconds($TimeoutSec)
while ((Get-Date) -lt $deadline) {
    $proc = Get-Process -Id $ProcessId -ErrorAction SilentlyContinue
    if ($proc -and $proc.MainWindowHandle -ne 0) {
        $hwnd = $proc.MainWindowHandle
        # 先尝试 WScript.Shell 激活（Windows 允许它抢前台）
        try {
            $shell = New-Object -ComObject WScript.Shell
            $shell.AppActivate($ProcessId) | Out-Null
        } catch { }
        try {
            if ([CinewallFocus]::IsIconic($hwnd)) {
                [CinewallFocus]::ShowWindow($hwnd, 9) | Out-Null   # SW_RESTORE
            }
            [CinewallFocus]::BringWindowToTop($hwnd) | Out-Null
            [CinewallFocus]::SetForegroundWindow($hwnd) | Out-Null
        } catch { }
        exit 0
    }
    Start-Sleep -Milliseconds 400
}

exit 0