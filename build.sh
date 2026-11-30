#!/bin/sh
# Builds CATATLAH from the repository root by delegating to catatlah/build.sh
# and mirroring catatlah/out/catatlah.jar to out/catatlah.jar.
set -e
cd "$(dirname "$0")"
sh catatlah/build.sh "$@"
mkdir -p out
cp catatlah/out/catatlah.jar out/catatlah.jar
