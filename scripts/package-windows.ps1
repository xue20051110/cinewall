# Build a portable Windows package (jar + trimmed JRE + config + launcher).
#
# Usage:
#   powershell -NoProfile -ExecutionPolicy Bypass -File scripts\package-windows.ps1
#   powershell ... -File scripts\package-windows.ps1 -SkipBuild   # reuse existing jar
#
# Output: dist\cinewall-<version>-windows\  and  dist\cinewall-<version>-windows.zip

param(
    [switch]$SkipBuild,
    [string]$JdkHome = ""
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

# ---------- 版本号 ----------
[xml]$pom = Get-Content (Join-Path $root "pom.xml")
$version = ($pom.project.version -replace "-SNAPSHOT$", "")
Write-Host "版本: $version" -ForegroundColor Cyan

# ---------- 构建 jar ----------
$jar = Join-Path $root "target\cinewall-$version-SNAPSHOT.jar"
if (-not $SkipBuild) {
    Write-Host "构建 jar..." -ForegroundColor Cyan
    & (Join-Path $root "mvnw.cmd") -B -ntp -DskipTests package
    if ($LASTEXITCODE -ne 0) { throw "Maven 构建失败" }
}
if (-not (Test-Path $jar)) {
    $candidate = Get-ChildItem (Join-Path $root "target") -Filter "cinewall-*.jar" |
        Where-Object { $_.Name -notlike "*sources*" } | Select-Object -First 1
    if (-not $candidate) { throw "找不到 jar，请先构建" }
    $jar = $candidate.FullName
}
Write-Host "jar: $jar" -ForegroundColor Cyan

# ---------- 找 jlink ----------
function Resolve-Jlink([string]$explicit) {
    if ($explicit -and (Test-Path (Join-Path $explicit "bin\jlink.exe"))) {
        return (Join-Path $explicit "bin\jlink.exe")
    }
    if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME "bin\jlink.exe"))) {
        return (Join-Path $env:JAVA_HOME "bin\jlink.exe")
    }
    $found = Get-ChildItem "$env:USERPROFILE\.jdks" -Recurse -Filter "jlink.exe" -ErrorAction SilentlyContinue |
        Sort-Object FullName -Descending | Select-Object -First 1
    if ($found) { return $found.FullName }
    return $null
}

$jlink = Resolve-Jlink $JdkHome
if (-not $jlink) { throw "找不到 jlink.exe，请用 -JdkHome 指定 JDK 目录（JDK 11+ 才有 jlink）" }
Write-Host "jlink: $jlink" -ForegroundColor Cyan

# ---------- 组装目录 ----------
$distRoot = Join-Path $root "dist"
$pkgName = "cinewall-$version-windows"
$out = Join-Path $distRoot $pkgName
if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory -Path $out -Force | Out-Null
New-Item -ItemType Directory -Path (Join-Path $out "config") -Force | Out-Null

Copy-Item $jar (Join-Path $out "cinewall.jar")
Copy-Item (Join-Path $root "scripts\package\application.yml") (Join-Path $out "config\application.yml")
Copy-Item (Join-Path $root "scripts\package\start.bat") (Join-Path $out "start.bat")
Copy-Item (Join-Path $root "scripts\package\使用说明.txt") (Join-Path $out "使用说明.txt")
if (Test-Path (Join-Path $root "LICENSE")) {
    Copy-Item (Join-Path $root "LICENSE") (Join-Path $out "LICENSE.txt")
}

# ---------- 裁剪 JRE ----------
# 模块按 Spring Boot + Tomcat + H2 + Jackson 所需的最小集合；漏了会启动报错，改完务必实测
$modules = @(
    "java.base", "java.compiler", "java.desktop", "java.instrument", "java.logging",
    "java.management", "java.naming", "java.net.http", "java.prefs", "java.rmi",
    "java.scripting", "java.security.jgss", "java.security.sasl", "java.sql",
    "java.transaction.xa", "java.xml", "java.xml.crypto", "jdk.crypto.cryptoki",
    "jdk.crypto.ec", "jdk.management", "jdk.naming.dns", "jdk.unsupported", "jdk.zipfs"
) -join ","

Write-Host "生成精简 JRE（约 1 分钟）..." -ForegroundColor Cyan
& $jlink --add-modules $modules --strip-debug --no-man-pages --no-header-files `
    --compress=2 --output (Join-Path $out "jre")
if ($LASTEXITCODE -ne 0) { throw "jlink 失败" }

# ---------- 打包 ----------
$zip = Join-Path $distRoot "$pkgName.zip"
if (Test-Path $zip) { Remove-Item $zip -Force }
Write-Host "压缩..." -ForegroundColor Cyan
Compress-Archive -Path (Join-Path $out "*") -DestinationPath $zip -CompressionLevel Optimal

$jarMb = [math]::Round((Get-Item (Join-Path $out "cinewall.jar")).Length / 1MB, 1)
$jreMb = [math]::Round(((Get-ChildItem (Join-Path $out "jre") -Recurse -File | Measure-Object Length -Sum).Sum) / 1MB, 1)
$zipMb = [math]::Round((Get-Item $zip).Length / 1MB, 1)

Write-Host ""
Write-Host "完成：" -ForegroundColor Green
Write-Host "  目录  dist\$pkgName\" -ForegroundColor Green
Write-Host ("  压缩  dist\$pkgName.zip  ({0} MB)" -f $zipMb) -ForegroundColor Green
Write-Host ("  jar {0} MB / jre {1} MB" -f $jarMb, $jreMb) -ForegroundColor DarkGray
Write-Host ""
Write-Host "下一步：用包里的 JRE 实测启动一次" -ForegroundColor Yellow
Write-Host "  cd dist\$pkgName; .\jre\bin\java.exe -jar cinewall.jar --server.port=8090 --cinewall.data-dir=./data-test" -ForegroundColor DarkGray