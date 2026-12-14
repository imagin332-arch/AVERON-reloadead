@echo off
setlocal
cd /d "%~dp0"
echo ==== AVERON: run Minecraft 26.1.2 with the mod (dev mode) ====
echo Folder: %CD%
echo.

if not exist build.gradle (
  echo [ERROR] build.gradle not found in this folder.
  echo Unzip the project and run run.bat from the folder that contains build.gradle.
  goto :fail
)

where java >nul 2>&1
if errorlevel 1 (
  echo [ERROR] Java not found. Install JDK 25 ^(Temurin^) and reopen cmd.
  goto :fail
)
java -version 2>&1 | findstr /R /C:"version \"25" >nul
if errorlevel 1 (
  echo [ERROR] Java 25 is required. Your java is:
  java -version
  echo Install JDK 25 and make sure JAVA_HOME points to it: %JAVA_HOME%
  goto :fail
)

if not exist gradlew.bat (
  where gradle >nul 2>&1
  if errorlevel 1 (
    echo [ERROR] Gradle not found. Install Gradle 9.5.0 from https://gradle.org/install and reopen cmd.
    goto :fail
  )
  echo Creating Gradle wrapper...
  call gradle wrapper --gradle-version 9.5.0
  if errorlevel 1 goto :fail
)

echo Starting... first run downloads Minecraft, it can take 5-15 minutes.
echo Full log is also saved to run.log
echo.
call gradlew.bat runClient > run.log 2>&1
type run.log | more
if errorlevel 1 goto :fail
goto :end

:fail
echo.
echo ==== FAILED. Copy the text above ^(or run.log^) and send it to the assistant. ====

:end
echo.
pause
endlocal
