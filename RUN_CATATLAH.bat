@echo off
setlocal enabledelayedexpansion
cd /d "%~dp0"

echo.
echo   ============================================================
echo     CATATLAH - My Ledger (Local Runner)
echo   ============================================================
echo.

set "JAVA_BIN="
if defined JAVA_HOME (
    if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_BIN=%JAVA_HOME%\bin\java.exe"
)
if not defined JAVA_BIN (
    for /f "delims=" %%i in ('where java 2^>nul') do (
        if not defined JAVA_BIN set "JAVA_BIN=%%i"
    )
)
if not defined JAVA_BIN (
    if exist ".jdk" (
        for /d %%d in (".jdk\*") do (
            if exist "%%d\bin\java.exe" set "JAVA_BIN=%%d\bin\java.exe"
        )
    )
)

if not defined JAVA_BIN (
    echo   [ERROR] Java 17 or newer was not found on this computer.
    echo.
    echo   Please install Java 17+ from:
    echo     https://adoptium.net/temurin/releases/?version=17
    echo.
    echo   After installing, double-click RUN_CATATLAH.bat again.
    echo.
    pause
    exit /b 1
)

if not exist "catatlah\out\catatlah.jar" (
    echo   Building CATATLAH first...
    where javac >nul 2>&1
    if errorlevel 1 (
        echo   [ERROR] catatlah\out\catatlah.jar is missing and javac was not found.
        pause
        exit /b 1
    )
    cd /d "%~dp0catatlah"
    if not exist "out\classes" mkdir "out\classes"
    dir /s /b src\*.java > out\sources.txt
    javac --release 17 -encoding UTF-8 -d out\classes @out\sources.txt
    if errorlevel 1 (
        echo   [ERROR] Build failed.
        pause
        exit /b 1
    )
    echo Main-Class: catatlah.Main> out\manifest.txt
    jar --create --file out\catatlah.jar --manifest out\manifest.txt -C out\classes .
    cd /d "%~dp0"
)

if /i "%~1"=="--console" (
    echo   Starting CATATLAH in terminal console mode...
) else (
    echo   [1/2] Starting CATATLAH local server...
    echo   [2/2] Opening your browser to:
    echo.
    echo         --^>  http://127.0.0.1:8080  ^<--
    echo.
    echo   If your browser does not open automatically, copy and open:
    echo     http://127.0.0.1:8080
    echo.
    echo   Demo login:  test  /  12345678
    echo   Keep this window open while using CATATLAH. Press Ctrl+C to stop.
    echo   ============================================================
    echo.
    start "" /b cmd /c "timeout /t 2 /nobreak >nul & start "" http://127.0.0.1:8080"
)

cd /d "%~dp0catatlah"
"%JAVA_BIN%" -jar "out\catatlah.jar" %*
if errorlevel 1 (
    echo.
    echo   [!] CATATLAH stopped with an error. See the message above.
    pause
)
