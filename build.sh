#!/usr/bin/env bash
# Compiles main and test sources against the vendored jars in lib/.
# No Maven: this sandbox has no route to Maven Central (see README), so
# the verified build/run/test path is plain javac + a fixed classpath,
# same approach as the plain-JDK companion port.
set -euo pipefail
cd "$(dirname "$0")"

rm -rf out out-test
mkdir -p out out-test

CP=$(find lib -name "*.jar" | tr '\n' ':')

echo "Compiling main sources..."
javac -parameters -cp "$CP" -d out $(find src/main/java -name "*.java")
cp src/main/resources/*.xml out/

echo "Compiling test sources..."
javac -parameters -cp "out:$CP" -d out-test $(find src/test/java -name "*.java")

echo "Build OK. Run ./test.sh to run tests, or ./run.sh to start the server."
