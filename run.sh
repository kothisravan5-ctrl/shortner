#!/usr/bin/env bash
# Starts the URL shortener on embedded Tomcat + Spring MVC, port 8080.
set -euo pipefail
cd "$(dirname "$0")"

if [ ! -d out ]; then
    ./build.sh
fi

CP=$(find lib -name "*.jar" | tr '\n' ':')
java -cp "out:$CP" com.assignment.shortener.config.Application
