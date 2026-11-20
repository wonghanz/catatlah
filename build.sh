#!/usr/bin/env bash
# Compile, run every test, and package the server. Exit code is non-zero if anything fails.
set -euo pipefail
cd "$(dirname "$0")"

if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
  JDK="$JAVA_HOME"
else
  JDK="$(ls -d .jdk/*/Contents/Home 2>/dev/null | head -1 || true)"
fi
if [ -z "$JDK" ] || [ ! -x "$JDK/bin/javac" ]; then
  echo "No JDK found. Set JAVA_HOME to a JDK 21 install." >&2
  exit 2
fi

OUT=out
rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/test-classes"

echo "== compile main"
"$JDK/bin/javac" --release 21 -Xlint:all -Werror -encoding UTF-8 -d "$OUT/classes" \
  $(find server/src/main/java -name '*.java')

echo "== compile tests"
"$JDK/bin/javac" --release 21 -encoding UTF-8 -cp "$OUT/classes" -d "$OUT/test-classes" \
  $(find server/src/test/java -name '*.java')

echo "== run tests"
"$JDK/bin/java" -cp "$OUT/classes:$OUT/test-classes" -Dcatatlah.webroot="$(pwd)/web" catatlah.test.TestRunner "$@"

echo "== package"
printf 'Main-Class: catatlah.Main\n' > "$OUT/manifest.txt"
"$JDK/bin/jar" --create --file "$OUT/catatlah.jar" --manifest "$OUT/manifest.txt" -C "$OUT/classes" .
echo "Built $OUT/catatlah.jar"
