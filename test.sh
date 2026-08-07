#!/usr/bin/env bash
# Runs the full test suite via the real JUnit 5 Platform Console Launcher
# (vendored at lib/junit-platform-console-standalone-*.jar).
set -euo pipefail
cd "$(dirname "$0")"

if [ ! -d out ] || [ ! -d out-test ]; then
    ./build.sh
fi

CP=$(find lib -name "*.jar" | tr '\n' ':')
CONSOLE_JAR=$(find lib -name "junit-platform-console-standalone*.jar")

java -jar "$CONSOLE_JAR" execute \
    --class-path="out:out-test:$CP" \
    --disable-banner --details=summary \
    --scan-classpath out-test
