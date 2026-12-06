#!/usr/bin/env bash
# プラグインのテストを実行する（JUnit 5）。
# 使い方: LOGBOOK_HOME=<logbook-kai.jar のあるフォルダ> bash plugin/test.sh
set -euo pipefail
: "${LOGBOOK_HOME:?LOGBOOK_HOME を logbook-kai.jar のあるフォルダに設定してください}"
cd "$(dirname "$0")"

JAVAC="${JAVA_HOME:+$JAVA_HOME/bin/}javac"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
JUNIT_VERSION=1.11.4
JUNIT_SHA256=b016ef6b1c3454d6d7c2c88ce081dabf289699686af6622d6e4e2e1b54b4a2fc
JUNIT=lib/junit-platform-console-standalone-$JUNIT_VERSION.jar
if [ ! -f "$JUNIT" ]; then
  mkdir -p lib
  curl -fsSL -o "$JUNIT.tmp" "https://repo1.maven.org/maven2/org/junit/platform/junit-platform-console-standalone/$JUNIT_VERSION/junit-platform-console-standalone-$JUNIT_VERSION.jar"
  echo "$JUNIT_SHA256  $JUNIT.tmp" | sha256sum -c --quiet
  mv "$JUNIT.tmp" "$JUNIT"
fi
case "$(uname -s)" in
  # Git Bash は ";" 区切りのクラスパスを書き換えて壊すので、変換を止めて Windows 形式のパスを渡す
  MINGW*|MSYS*|CYGWIN*) SEP=";"; LOGBOOK_HOME="$(cygpath -m "$LOGBOOK_HOME")"; export MSYS2_ARG_CONV_EXCL="*" ;;
  *) SEP=":" ;;
esac
CP="$LOGBOOK_HOME/logbook-kai.jar"

rm -rf out/test-classes
mkdir -p out/test-classes
"$JAVAC" -J-Duser.language=en --release 21 -proc:none -encoding UTF-8 -cp "$CP$SEP$JUNIT" -d out/test-classes $(find src test -name '*.java')
"$JAVA" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "out/test-classes$SEP$CP$SEP$JUNIT" \
  org.junit.platform.console.ConsoleLauncher execute --disable-banner --details=summary --scan-class-path out/test-classes
