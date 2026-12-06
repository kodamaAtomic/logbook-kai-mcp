#!/usr/bin/env bash
# Claude デスクトップアプリ用の拡張機能（.mcpb）を作る。先に plugin/build.sh で jar を作っておく。
set -euo pipefail
: "${LOGBOOK_HOME:?航海日誌のフォルダ（logbook-kai.jar がある場所）を LOGBOOK_HOME に指定してください}"
cd "$(dirname "$0")/.."
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
JAR_TOOL="${JAVA_HOME:+$JAVA_HOME/bin/}jar"
PLUGIN=plugin/out/logbook-mcp-plugin.jar
[ -f "$PLUGIN" ] || { echo "先に plugin/build.sh を実行してください" >&2; exit 1; }
case "$(uname -s)" in
  # Git Bash は ";" 区切りのクラスパスを書き換えて壊すので、変換を止めて Windows 形式のパスを渡す
  MINGW*|MSYS*|CYGWIN*) SEP=";"; LOGBOOK_HOME="$(cygpath -m "$LOGBOOK_HOME")"; export MSYS2_ARG_CONV_EXCL="*" ;;
  *) SEP=":" ;;
esac

rm -rf mcpb/out
mkdir -p mcpb/out/stage/server
# 航海日誌が動いていないときに返すツール一覧。プラグインと同じ定義から作る
"$JAVA" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$PLUGIN$SEP$LOGBOOK_HOME/logbook-kai.jar" logbookmcp.Main tools-json > mcpb/out/stage/server/tools.json
cp mcpb/manifest.json mcpb/out/stage/
cp mcpb/server/index.js mcpb/out/stage/server/
(cd mcpb/out/stage && "$JAR_TOOL" cfM ../logbook-kai-mcp.mcpb .)
echo "built: $(pwd)/mcpb/out/logbook-kai-mcp.mcpb"
