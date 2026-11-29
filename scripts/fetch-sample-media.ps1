# 拉几个公开授权的示例视频，方便第一次跑起来就能看到影视墙
# 用法：pwsh scripts\fetch-sample-media.ps1
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$target = Join-Path $root 'sample-media'
New-Item -ItemType Directory -Force $target | Out-Null

$url = 'https://www.w3schools.com/html/mov_bbb.mp4'
$tmp = Join-Path $env:TEMP 'cinewall-sample.mp4'

Write-Host "下载示例视频: $url"
Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile $tmp

$names = @(
    '流浪地球2.2023.1080p.mp4',
    '星际穿越.2014.1080p.mp4',
    '肖申克的救赎.1994.1080p.mp4',
    '让子弹飞.2010.1080p.mp4',
    '三体.S01E01.1080p.mp4',
    '三体.S01E02.1080p.mp4',
    '三体.S01E03.1080p.mp4'
)

foreach ($name in $names) {
    Copy-Item -LiteralPath $tmp -Destination (Join-Path $target $name) -Force
}

Write-Host "已生成 $($names.Count) 个示例文件到 $target"
Write-Host "下一步：启动后端后点『扫描媒体库』"