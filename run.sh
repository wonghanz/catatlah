#!/bin/sh
# Starts CATATLAH from the repository root (delegates to catatlah/run.sh).
set -e
cd "$(dirname "$0")"
exec sh catatlah/run.sh "$@"
