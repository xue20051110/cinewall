# Bring a window to the foreground once (no always-on-top).
# Usage: powershell -NoProfile -ExecutionPolicy Bypass -File focus-window.ps1 -ProcessId 1234
#
# 为什么这么啰嗦：Windows 只允许"当前拥有前台窗口的进程"把前台交给别人，
# 后台进程直接调 SetForegroundWindow 会被静默忽略。绕过方法是先模拟一次 ALT 键，
# 再 AttachThreadInput 到前台线程，系统就会放行。
#
# Keep this file ASCII-only: Windows PowerShell 5.1 reads BOM-less UTF-8 as ANSI.

param(
    [Parameter(Mandatory = $true)][int]$ProcessId,
    [int]$TimeoutSec = 15
)

$ErrorActionPreference = "SilentlyContinue"

$logFile = Join-Path $env:TEMP "cinewall-focus.log"
function Write-Log($msg) {
    try {
        $line = "{0} [pid {1}] {2}" -f (Get-Date -Format "HH:mm:ss"), $ProcessId, $msg
        Add-Content -Path $logFile -Value $line -Encoding UTF8
    } catch { }
}

$sig = @"
using System;
using System.Runtime.InteropServices;
public class CinewallFocus {
    [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr hWnd);
    [DllImport("user32.dll")] public static extern bool BringWindowToTop(IntPtr hWnd);
    [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);
    [DllImport("user32.dll")] public static extern bool IsIconic(IntPtr hWnd);
    [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
    [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint processId);
    [DllImport("user32.dll")] public static extern bool AttachThreadInput(uint idAttach, uint idAttachTo, bool fAttach);
    [DllImport("user32.dll")] public static extern void keybd_event(byte bVk, byte bScan, uint dwFlags, UIntPtr extraInfo);
    [DllImport("kernel32.dll")] public static extern uint GetCurrentThreadId();
}
"@

try {
    Add-Type -TypeDefinition $sig -ErrorAction Stop
} catch {
    Write-Log ("Add-Type failed: " + $_.Exception.Message)
    exit 0
}

function Activate-Window([IntPtr]$hwnd) {
    if ($hwnd -eq [IntPtr]::Zero) { return $false }

    # 1) 模拟 ALT：让系统认为用户刚操作过键盘，解除前台锁定
    [CinewallFocus]::keybd_event(0x12, 0, 0, [UIntPtr]::Zero)   # ALT down
    [CinewallFocus]::keybd_event(0x12, 0, 2, [UIntPtr]::Zero)   # ALT up

    # 2) 附加到当前前台线程，共享输入状态
    $foreground = [CinewallFocus]::GetForegroundWindow()
    $dummy = [uint32]0
    $fgThread = [CinewallFocus]::GetWindowThreadProcessId($foreground, [ref]$dummy)
    $ownThread = [CinewallFocus]::GetCurrentThreadId()
    $attached = $false
    if ($fgThread -ne 0 -and $fgThread -ne $ownThread) {
        $attached = [CinewallFocus]::AttachThreadInput($fgThread, $ownThread, $true)
    }

    if ([CinewallFocus]::IsIconic($hwnd)) {
        [CinewallFocus]::ShowWindow($hwnd, 9) | Out-Null   # SW_RESTORE
    }
    [CinewallFocus]::BringWindowToTop($hwnd) | Out-Null
    $ok = [CinewallFocus]::SetForegroundWindow($hwnd)

    if ($attached) {
        [CinewallFocus]::AttachThreadInput($fgThread, $ownThread, $false) | Out-Null
    }
    return $ok
}

$deadline = (Get-Date).AddSeconds($TimeoutSec)
while ((Get-Date) -lt $deadline) {
    $proc = Get-Process -Id $ProcessId -ErrorAction SilentlyContinue
    if ($proc -and $proc.MainWindowHandle -ne 0) {
        $hwnd = $proc.MainWindowHandle
        $ok = Activate-Window $hwnd
        if ($ok) {
            Write-Log "activated OK"
            exit 0
        }
        # 失败再试几次（mpv 窗口刚创建时可能还不接受激活）
        Start-Sleep -Milliseconds 500
        $ok = Activate-Window $hwnd
        Write-Log ("activated=" + $ok)
        exit 0
    }
    Start-Sleep -Milliseconds 400
}

Write-Log "timeout: window not found"
exit 0