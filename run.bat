@echo off
setlocal
cd /d "%~dp0"
if exist "%JAVA_HOME%\bin\javac.exe" set "PATH=%JAVA_HOME%\bin;%PATH%"
if not defined JAVA_HOME for /d %%J in ("%ProgramFiles%\Java\jdk-*") do if exist "%%~fJ\bin\javac.exe" set "PATH=%%~fJ\bin;%PATH%"
if not exist build mkdir build
javac --release 17 -encoding UTF-8 -cp "lib/*" -d build src\main\java\recipes\*.java
if errorlevel 1 goto failed
if /I "%~1"=="test" goto test
java -cp "build;lib/*;src/main/resources" recipes.Main --open
if errorlevel 1 goto failed
exit /b 0
:test
javac --release 17 -encoding UTF-8 -cp "build;lib/*" -d build src\test\java\recipes\Checks.java
if errorlevel 1 exit /b 1
java -cp "build;lib/*;src/main/resources" recipes.Checks
exit /b %errorlevel%
:failed
echo Check JDK 17 or newer, the lib folder, database settings and port availability.
pause
exit /b 1
