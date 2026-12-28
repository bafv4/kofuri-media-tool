@echo off
rem Build with the JDK (11 or later) only: no external libraries or build tools.
rem Only the entry-point sources are named; javac finds the rest through -sourcepath,
rem so the build also works when the folder path contains spaces or non-ASCII characters.
rem (This file is kept ASCII-only so that it runs under any console code page.)
setlocal
cd /d "%~dp0"
if exist build rmdir /s /q build
mkdir build\classes build\test
if not exist dist mkdir dist
javac --release 11 -encoding UTF-8 -sourcepath src -d build\classes src\kofuri\Main.java || exit /b 1
jar --create --file dist\kofuri-media-tool.jar --main-class kofuri.Main -C build\classes . || exit /b 1
javac --release 11 -encoding UTF-8 -sourcepath test -cp build\classes -d build\test test\kofuri\CoreTest.java || exit /b 1
java -cp build\classes;build\test kofuri.CoreTest || exit /b 1
echo Build finished: dist\kofuri-media-tool.jar
