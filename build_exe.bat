@echo off
REM build_exe.bat (lives in rinex_parser/)

call gradlew.bat clean jar
if %ERRORLEVEL% neq 0 (
    echo Build failed!
    pause
    exit /b 1
)

if exist "app\build\libs\output" rmdir /s /q "app\build\libs\output"

"C:\Program Files\Java\jdk-21\bin\jpackage.exe" ^
    --type app-image ^
    --input app\build\libs\jar ^
    --main-jar RINEXSolver-1.1.jar ^
    --main-class rinex.MainGUI ^
    --name RINEXSolver ^
    --dest dist ^
    --icon app\src\main\resources\psiaki_hip.ico ^
    --win-console --verbose

echo.
echo Done! Executable is in app\build\libs\output\RINEXSolver\
pause