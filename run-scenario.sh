#!/usr/bin/env bash
# Runs one of the five orchestrator scenarios.
# Usage: ./run-scenario.sh greenfield|brownfield|ambiguous|guardrail|resilience
set -euo pipefail
cd "$(dirname "$0")"

if [ ! -d out ] || [ ! -d out-test ]; then
    ./build.sh
fi

case "${1:-}" in
    greenfield)  CLASS=com.assignment.orchestrator.scenarios.GreenfieldScenario ;;
    brownfield)  CLASS=com.assignment.orchestrator.scenarios.BrownfieldScenario ;;
    ambiguous)   CLASS=com.assignment.orchestrator.scenarios.AmbiguousScenario ;;
    guardrail)   CLASS=com.assignment.orchestrator.scenarios.GuardrailRejectionScenario ;;
    resilience)  CLASS=com.assignment.orchestrator.scenarios.ResilienceScenario ;;
    *)
        echo "Usage: $0 greenfield|brownfield|ambiguous|guardrail|resilience" >&2
        exit 1
        ;;
esac

CP=$(find lib -name "*.jar" | tr '\n' ':')
java -cp "out:$CP" "$CLASS"
