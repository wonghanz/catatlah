#!/bin/bash
# Double-click on macOS to start CATATLAH and open http://127.0.0.1:8080
cd "$(dirname "$0")" || exit 1

echo ""
echo "  ============================================================"
echo "    CATATLAH - My Ledger (Mac Local Runner)"
echo "  ============================================================"
echo ""

find_java() {
  if [ -n "$JAVA_HOME" ] && "$JAVA_HOME/bin/java" -version >/dev/null 2>&1; then
    echo "$JAVA_HOME/bin/java"
    return 0
  fi
  if [ -d ".jdk" ]; then
    local bundled
    bundled="$(ls -d .jdk/*/Contents/Home/bin/java 2>/dev/null | head -1)"
    if [ -n "$bundled" ] && "$bundled" -version >/dev/null 2>&1; then
      echo "$bundled"
      return 0
    fi
  fi
  local jhome
  jhome="$(/usr/libexec/java_home -v 17+ 2>/dev/null || true)"
  if [ -n "$jhome" ] && "$jhome/bin/java" -version >/dev/null 2>&1; then
    echo "$jhome/bin/java"
    return 0
  fi
  if [ -x "/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/java" ]; then
    echo "/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/java"
    return 0
  fi
  if command -v java >/dev/null 2>&1 && java -version >/dev/null 2>&1; then
    command -v java
    return 0
  fi
  return 1
}

JAVA_BIN="$(find_java || true)"
if [ -z "$JAVA_BIN" ]; then
  echo "  [ERROR] Java 17 or newer was not found on this Mac."
  echo ""
  echo "  Please install Java 17+ (Apple Silicon / Intel) from:"
  echo "    https://adoptium.net/temurin/releases/?version=17"
  echo ""
  echo "  After installing, double-click RUN_CATATLAH_MAC.command again."
  echo ""
  printf "  Press Enter to close..."
  read -r _
  exit 1
fi

if [ ! -f "catatlah/out/catatlah.jar" ]; then
  echo "  Building CATATLAH first..."
  JAVA_HOME="$(dirname "$(dirname "$JAVA_BIN")")" sh catatlah/build.sh || {
    echo ""
    echo "  [!] Build failed."
    printf "  Press Enter to close..."
    read -r _
    exit 1
  }
fi

if [ "$1" = "--console" ]; then
  echo "  Starting CATATLAH in terminal console mode..."
else
  echo "  [1/2] Starting CATATLAH local server..."
  echo "  [2/2] Opening your browser to:"
  echo ""
  echo "        -->  http://127.0.0.1:8080  <--"
  echo ""
  echo "  If your browser does not open automatically, copy and open:"
  echo "    http://127.0.0.1:8080"
  echo ""
  echo "  Demo login:  test  /  12345678"
  echo "  Keep this Terminal window open while using CATATLAH. Press Ctrl+C to stop."
  echo "  ============================================================"
  echo ""
  (sleep 2 && open "http://127.0.0.1:8080") >/dev/null 2>&1 &
fi

cd catatlah || exit 1
"$JAVA_BIN" -jar out/catatlah.jar "$@"
status=$?
if [ "$status" -ne 0 ]; then
  echo ""
  echo "  [!] CATATLAH stopped with code $status."
  printf "  Press Enter to close..."
  read -r _
fi
