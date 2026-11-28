#!/bin/sh
# Starts CATATLAH: Java backend + HTML book at http://127.0.0.1:8080 (settings in .env).
# Add --console for the terminal version. Run ./build.sh first.
cd "$(dirname "$0")"
if [ -n "$JAVA_HOME" ]; then BIN="$JAVA_HOME/bin/"
elif [ -d ../.jdk ]; then BIN="$(ls -d ../.jdk/*/Contents/Home 2>/dev/null | head -1)/bin/"
else BIN=""; fi
[ -f out/catatlah.jar ] || ./build.sh
exec "${BIN}java" ${JAVA_OPTS:-} -jar out/catatlah.jar "$@"
