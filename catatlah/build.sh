#!/bin/sh
# Builds CATATLAH (Java backend + HTML front end), runs every test, and makes out/catatlah.jar.
# Needs JDK 17 or newer. Uses $JAVA_HOME, else the JDK in ../.jdk, else java on PATH.
set -e
cd "$(dirname "$0")"
if [ -n "$JAVA_HOME" ]; then BIN="$JAVA_HOME/bin/"
elif [ -d ../.jdk ]; then BIN="$(ls -d ../.jdk/*/Contents/Home 2>/dev/null | head -1)/bin/"
else BIN=""; fi

rm -rf out && mkdir -p out/classes out/test-classes
"${BIN}javac" --release 17 -Xlint:all -Werror -encoding UTF-8 -d out/classes $(find src -name '*.java')
"${BIN}javac" --release 17 -Xlint:all -Werror -encoding UTF-8 -cp out/classes -d out/test-classes $(find test -name '*.java')
"${BIN}java" -cp out/classes:out/test-classes catatlah.TestRunner src
printf 'Main-Class: catatlah.Main\n' > out/manifest.txt
"${BIN}jar" --create --file out/catatlah.jar --manifest out/manifest.txt -C out/classes .
echo "Built out/catatlah.jar   Run: ./run.sh  (or java -jar out/catatlah.jar --console)"
