@echo off
chcp 65001 >nul
echo === [1/3] Build lõi Rust (.dll) ===
cd /d "%~dp0rust_core"
cargo build --release
if errorlevel 1 (
    echo [LOI] Build Rust that bai! Kiem tra da cai rustup/cargo chua.
    pause
    exit /b 1
)

echo === [2/3] Copy litematica_autobuild_core.dll vao resources/natives/ ===
if not exist "%~dp0fabric_mod\src\main\resources\natives" mkdir "%~dp0fabric_mod\src\main\resources\natives"
copy /Y "%~dp0rust_core\target\release\litematica_autobuild_core.dll" "%~dp0fabric_mod\src\main\resources\natives\litematica_autobuild_core.dll"

echo === [3/3] Kiem tra Gradle & Build Fabric Mod (.jar) ===
cd /d "%~dp0fabric_mod"
if exist "gradlew.bat" (
    call gradlew.bat build
) else (
    echo [LUU Y] Chua co Gradle Wrapper (gradlew.bat).
    echo Hay mo thu muc fabric_mod bang IntelliJ IDEA (dung JDK 25) hoac cai Gradle roi chay:
    echo   gradle wrapper ^&^& gradlew.bat build
)
echo === HOAN TAT ===
pause
