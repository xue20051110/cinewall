@echo off
chcp 65001 >nul
title 小雪影视墙
cd /d "%~dp0"

set "JAVA=jre\bin\java.exe"
if not exist "%JAVA%" set "JAVA=java"

echo.
echo   小雪影视墙 正在启动...
echo   关闭这个窗口就会停止服务
echo.

start "" "%JAVA%" -Dfile.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -jar cinewall.jar --spring.config.additional-location=file:./config/

echo   等待服务就绪...
:wait
timeout /t 2 >nul
curl -s -o nul --max-time 2 http://127.0.0.1:8080/api/config && goto open
goto wait

:open
start "" http://localhost:8080
echo   已在浏览器打开 http://localhost:8080
echo.
echo   如果浏览器没自动打开，手动访问上面的地址
echo   退出请关掉本窗口（或按 Ctrl+C）
echo.
pause >nul