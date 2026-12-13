#!/usr/bin/env bash
# Unit test logika murni di JVM (tanpa Android/emulator).
set -euo pipefail
APP_DIR="$(cd "$(dirname "$0")" && pwd)"
if [ -z "${JAVA_HOME:-}" ] && [ -d "$HOME/workspace/tools/jdk" ]; then
  JAVA_HOME="$HOME/workspace/tools/jdk"
fi
if [ -n "${JAVA_HOME:-}" ]; then
  export JAVA_HOME
  export PATH="$JAVA_HOME/bin:$PATH"
fi
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
javac -encoding UTF-8 -d "$OUT" \
  "$APP_DIR/src/id/my/sbmedia/stormpassage/Catalog.java" \
  "$APP_DIR/src/id/my/sbmedia/stormpassage/Rules.java" \
  "$APP_DIR/src/id/my/sbmedia/stormpassage/Sea.java" \
  "$APP_DIR/src/id/my/sbmedia/stormpassage/Vessel.java" \
  "$APP_DIR/src/id/my/sbmedia/stormpassage/Mat.java" \
  "$APP_DIR/src/id/my/sbmedia/stormpassage/ShipLayout.java" \
  "$APP_DIR/src/id/my/sbmedia/stormpassage/MissionSim.java" \
  "$APP_DIR/src/id/my/sbmedia/stormpassage/Engine.java" \
  "$APP_DIR/test/LogicTest.java"
java -cp "$OUT" LogicTest
