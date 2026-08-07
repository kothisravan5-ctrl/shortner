@echo off
REM Starts the URL shortener on embedded Tomcat + Spring MVC, port 8080.
setlocal enabledelayedexpansion
cd /d "%~dp0"

if not exist out call build.bat

set CP=
for %%f in (lib\*.jar) do set CP=!CP!%%f;

java -cp "out;%CP%" com.assignment.shortener.config.Application
