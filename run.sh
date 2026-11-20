#!/usr/bin/env bash
# Starts the server on PORT (default 8080), serving the web book from ./web and storing events in ./data.
set -euo pipefail
cd "$(dirname "$0")"
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
  JAVA="$JAVA_HOME/bin/java"
else
  JAVA="$(ls -d .jdk/*/Contents/Home 2>/dev/null | head -1)/bin/java"
fi
[ -f out/catatlah.jar ] || ./build.sh
exec "$JAVA" -jar out/catatlah.jar
