@echo off
REM Runs one of the five orchestrator scenarios.
REM Usage: run-scenario.bat greenfield|brownfield|ambiguous|guardrail|resilience
setlocal enabledelayedexpansion
cd /d "%~dp0"

if not exist out call build.bat
if not exist out-test call build.bat

set NAME=%1
set CLASS=

if "%NAME%"=="greenfield" set CLASS=com.assignment.orchestrator.scenarios.GreenfieldScenario
if "%NAME%"=="brownfield" set CLASS=com.assignment.orchestrator.scenarios.BrownfieldScenario
if "%NAME%"=="ambiguous"  set CLASS=com.assignment.orchestrator.scenarios.AmbiguousScenario
if "%NAME%"=="guardrail"  set CLASS=com.assignment.orchestrator.scenarios.GuardrailRejectionScenario
if "%NAME%"=="resilience" set CLASS=com.assignment.orchestrator.scenarios.ResilienceScenario

if "%CLASS%"=="" (
    echo Usage: run-scenario.bat greenfield^|brownfield^|ambiguous^|guardrail^|resilience
    exit /b 1
)

set CP=
for %%f in (lib\*.jar) do set CP=!CP!%%f;

java -cp "out;%CP%" %CLASS%
