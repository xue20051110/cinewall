# 在 OpenList 里加一个「本机存储」，指向 sample-media，用于验证 WebDAV 链路
#
# 用法：
#   pwsh scripts\setup-openlist.ps1 -Password "初始admin密码"
#
# 它会：登录 -> 创建 /示例 挂载 -> 用 PROPFIND 验证能不能列目录

param(
    [string]$BaseUrl = "http://127.0.0.1:5244",
    [Parameter(Mandatory = $true)][string]$Password,
    [string]$Username = "admin",
    [string]$MountPath = "/示例",
    [string]$RootFolder = "D:\code\film-play\sample-media"
)

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

Write-Host "1) 登录 OpenList ..."
$loginBody = @{ username = $Username; password = $Password } | ConvertTo-Json -Compress
$login = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/auth/login" `
    -ContentType 'application/json; charset=utf-8' -Body ([System.Text.Encoding]::UTF8.GetBytes($loginBody))

if ($login.code -ne 200) {
    throw "登录失败（$($login.code)）：$($login.message)"
}
$token = $login.data.token
Write-Host "   登录成功"

Write-Host "2) 创建本机存储 $MountPath -> $RootFolder ..."
$addition = @{
    root_folder_path = $RootFolder
    thumbnail        = $false
    show_hidden      = $false
} | ConvertTo-Json -Compress

$storageBody = @{
    mount_path       = $MountPath
    order            = 0
    driver           = "Local"
    cache_expiration = 30
    status           = 1
    addition         = $addition
} | ConvertTo-Json -Compress

try {
    $created = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/admin/storage/create" `
        -Headers @{ Authorization = $token } `
        -ContentType 'application/json; charset=utf-8' -Body ([System.Text.Encoding]::UTF8.GetBytes($storageBody))
    if ($created.code -eq 200) {
        Write-Host "   创建成功"
    } else {
        Write-Host "   返回：$($created.message)（可能已存在，继续验证）"
    }
} catch {
    Write-Host "   创建失败：$($_.Exception.Message)（可能已存在，继续验证）"
}

Write-Host "3) PROPFIND 验证 /dav/ ..."
$xmlText = curl.exe -s -u "$($Username):$($Password)" -X PROPFIND "$BaseUrl/dav/" -H "Depth: 1"
if (-not $xmlText) {
    Write-Host "   没有返回内容，检查地址和密码"
    exit 1
}
$count = ([regex]::Matches($xmlText, 'response')).Count
Write-Host "   返回 $count 个 <response> 节点"
$xmlText.Substring(0, [Math]::Min(500, $xmlText.Length))