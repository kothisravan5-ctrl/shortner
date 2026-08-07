@echo off
REM Compiles main and test sources against the vendored jars in lib\.
REM Windows equivalent of build.sh -- same logic, ; classpath separator
REM instead of :, dir /s /b instead of find, javac @argfile instead of
REM command-line expansion (Windows has a much lower command-line length
REM limit than Unix shells, and this project has 60+ source files).
setlocal enabledelayedexpansion
cd /d "%~dp0"

if exist out rmdir /s /q out
if exist out-test rmdir /s /q out-test
mkdir out
mkdir out-test

set CP=
for %%f in (lib\*.jar) do set CP=!CP!%%f;

echo Compiling main sources...
dir /s /b src\main\java\*.java > main-sources.txt
javac -parameters -cp "%CP%" -d out @main-sources.txt
if errorlevel 1 (
    del main-sources.txt
    echo Build FAILED compiling main sources.
    exit /b 1
)
del main-sources.txt
copy src\main\resources\*.xml out\ >nul

echo Compiling test sources...
dir /s /b src\test\java\*.java > test-sources.txt
javac -parameters -cp "out;%CP%" -d out-test @test-sources.txt
if errorlevel 1 (
    del test-sources.txt
    echo Build FAILED compiling test sources.
    exit /b 1
)
del test-sources.txt

echo Build OK. Run test.bat to run tests, or run.bat to start the server.
