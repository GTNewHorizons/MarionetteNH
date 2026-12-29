@echo off
goto :run
rem Old launchers resume below.      
exit /b
:run
rem cmd reads a batch file as it runs it, so a copy still running when this file changes goes on from the byte it had
rem got to. The one-line launcher this replaced ended at byte 58, which is why exit /b sits there. Keep it there.
rem
rem Runs the release built from master (releases\current, see scripts\release.py). bin\marionette-dev runs the
rem working tree's build instead.
setlocal
set "MARIONETTE_JAR="
set "MARIONETTE_RELEASE="
if exist "%~dp0..\releases\current" set /p MARIONETTE_RELEASE=<"%~dp0..\releases\current"
if defined MARIONETTE_RELEASE if exist "%~dp0..\releases\%MARIONETTE_RELEASE%\marionette.jar" set "MARIONETTE_JAR=%~dp0..\releases\%MARIONETTE_RELEASE%\marionette.jar"
if not defined MARIONETTE_JAR if not exist "%~dp0..\build\cli\marionette.jar" (
    echo {"ok":false,"error":{"code":"no_release","message":"no release built yet, run: python scripts/release.py --skip-tests (in the MarionetteNH folder, a minute, or many the first time)"}}
    exit /b 1
)
if not defined MARIONETTE_JAR (
    echo marionette: no release in releases yet, running the working tree build. python scripts\release.py makes one. 1>&2
    set "MARIONETTE_JAR=%~dp0..\build\cli\marionette.jar"
)
java -jar "%MARIONETTE_JAR%" %*
