@echo off
setlocal
cd /d "%~dp0"
echo ==== AVERON: build jar and install into mods ====
echo Folder: %CD%
echo.

if not exist build.gradle (
  echo [ERROR] build.gradle not found in this folder.
  goto :fail
)
where java >nul 2>&1
if errorlevel 1 (
  echo [ERROR] Java not found. Install JDK 25 and reopen cmd.
  goto :fail
)
java -version 2>&1 | findstr /R /C:"version \"25" >nul
if errorlevel 1 (
  echo [ERROR] Java 25 is required. Your java is:
  java -version
  goto :fail
)
if not exist gradlew.bat (
  where gradle >nul 2>&1
  if errorlevel 1 (
    echo [ERROR] Gradle 9.5.0 not found. Install it and reopen cmd.
    goto :fail
  )
  call gradle wrapper --gradle-version 9.5.0
  if errorlevel 1 goto :fail
)

call gradlew.bat build --no-daemon > build.log 2>&1
type build.log | more
findstr /C:"BUILD SUCCESSFUL" build.log >nul
if errorlevel 1 (
  echo [ERROR] Build failed. Send the text above ^(What went wrong / error:^) or build.log to the assistant.
  goto :fail
)

set "MODS=%APPDATA%\.minecraft\mods"
if not exist "%MODS%" mkdir "%MODS%"
del /q "%MODS%\averon-*.jar" 2>nul
for %%F in (build\libs\averon-*.jar) do (
  echo %%F | findstr /C:"-sources" >nul
  if errorlevel 1 (
    copy /y "%%F" "%MODS%\" >nul
    echo Installed: %%~nxF
  )
)
echo.
echo Done. Put Fabric API 0.155.0+26.1.2 into the mods folder too and launch the Fabric Loader 26.1.2 profile.
goto :end

:fail
echo.
echo ==== FAILED ====

:end
echo.
pause
endlocal
