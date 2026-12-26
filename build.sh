#!/bin/sh
# usage: ./build.sh /path/to/Mindustry.jar [/path/to/android.jar]
# With an android.jar and d8 on the PATH, the jar also works on Android.
set -e
mkdir -p build
out=$(mktemp -d build/tmp.XXXXXX)
javac --release 17 -d "$out/classes" -cp "$1" src/researchlabs/*.java
jar cf build/ResearchLabs.jar -C "$out/classes" . -C assets . mod.hjson icon.png
if [ -n "$2" ]; then
  d8 --lib "$2" --classpath "$1" --min-api 14 --output "$out/dex.zip" build/ResearchLabs.jar
  unzip -q -o "$out/dex.zip" classes.dex -d "$out"
  jar uf build/ResearchLabs.jar -C "$out" classes.dex
fi
