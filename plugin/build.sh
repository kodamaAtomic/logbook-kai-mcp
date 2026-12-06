#!/usr/bin/env bash
# 航海日誌改プラグイン logbook-mcp-plugin.jar をビルドする。
# 使い方: LOGBOOK_HOME=<logbook-kai.jar のあるフォルダ> bash plugin/build.sh
set -euo pipefail
: "${LOGBOOK_HOME:?LOGBOOK_HOME を logbook-kai.jar のあるフォルダに設定してください}"
cd "$(dirname "$0")"

JAVAC="${JAVA_HOME:+$JAVA_HOME/bin/}javac"
JAR="${JAVA_HOME:+$JAVA_HOME/bin/}jar"

rm -rf out
mkdir -p out/classes
"$JAVAC" -J-Duser.language=en --release 21 -proc:none -encoding UTF-8 -cp "$LOGBOOK_HOME/logbook-kai.jar" -d out/classes $(find src -name '*.java')
cp -r resources/META-INF out/classes/
rm out/classes/META-INF/MANIFEST.MF
"$JAR" cfm out/logbook-mcp-plugin.jar resources/META-INF/MANIFEST.MF -C out/classes .
echo "built: $(pwd)/out/logbook-mcp-plugin.jar"
