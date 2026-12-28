@echo off
rem JDK 11 以降の javac / jar だけでビルドします（外部ライブラリ・ビルドツール不要）。
setlocal
cd /d "%~dp0"
if exist build rmdir /s /q build
mkdir build\classes build\test
if not exist dist mkdir dist
dir /s /b src\*.java > build\sources.txt
javac --release 11 -encoding UTF-8 -d build\classes @build\sources.txt || exit /b 1
jar --create --file dist\kofuri-media-tool.jar --main-class kofuri.Main -C build\classes . || exit /b 1
dir /s /b test\*.java > build\test-sources.txt
javac --release 11 -encoding UTF-8 -cp build\classes -d build\test @build\test-sources.txt || exit /b 1
java -cp build\classes;build\test kofuri.CoreTest || exit /b 1
echo ビルド完了: dist\kofuri-media-tool.jar
