#!/bin/sh
set -eu
cd "$(dirname "$0")"
mkdir -p build
javac --release 17 -encoding UTF-8 -cp 'lib/*' -d build src/main/java/recipes/*.java
if [ "${1:-}" = test ]; then
  javac --release 17 -encoding UTF-8 -cp 'build:lib/*' -d build src/test/java/recipes/Checks.java
  exec java -cp 'build:lib/*:src/main/resources' recipes.Checks
fi
exec java -cp 'build:lib/*:src/main/resources' recipes.Main --open
