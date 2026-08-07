@echo off
REM Runs the full test suite via the real JUnit 5 Platform Console
REM Launcher (vendored at lib\junit-platform-console-standalone-*.jar).
setlocal enabledelayedexpansion
cd /d "%~dp0"

if not exist out call build.bat
if not exist out-test call build.bat

set CP=
for %%f in (lib\*.jar) do set CP=!CP!%%f;

set CONSOLE_JAR=
for %%f in (lib\junit-platform-console-standalone*.jar) do set CONSOLE_JAR=%%f

java -jar "%CONSOLE_JAR%" execute --class-path="out;out-test;%CP%" --disable-banner --details=summary --scan-classpath out-test
