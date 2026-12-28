#!/bin/sh
# JDK 11 以降の javac / jar だけでビルドします（外部ライブラリ・ビルドツール不要）。
set -e
cd "$(dirname "$0")"
rm -rf build
mkdir -p build/classes build/test dist
find src -name '*.java' > build/sources.txt
javac --release 11 -encoding UTF-8 -d build/classes @build/sources.txt
jar --create --file dist/kofuri-media-tool.jar --main-class kofuri.Main -C build/classes .
find test -name '*.java' > build/test-sources.txt
javac --release 11 -encoding UTF-8 -cp build/classes -d build/test @build/test-sources.txt
java -Dfile.encoding=UTF-8 -cp build/classes:build/test kofuri.CoreTest
echo "ビルド完了: dist/kofuri-media-tool.jar"
