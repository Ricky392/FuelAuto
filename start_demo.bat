@echo off
setlocal
powershell -NoLogo -ExecutionPolicy Bypass -File "%~dp0start_demo.ps1"
if errorlevel 1 (
    echo.
    echo [FuelAuto] Errore durante l'avvio della demo.
    pause
)
endlocal
