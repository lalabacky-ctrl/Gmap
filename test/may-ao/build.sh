#!/bin/bash
# Ghép xe giả vào AutoKey.apk (chỉ để thử trên máy ảo): build.sh <AutoKey.apk> <file_ra.apk> <platform.p12>
set -e
F=$(cd "$(dirname "$0")" && pwd)
BT=$ANDROID_HOME/build-tools/34.0.0
JAR=$ANDROID_HOME/platforms/android-34/android.jar
W=$(mktemp -d)
javac -nowarn -parameters -encoding utf-8 -source 8 -target 8 -cp "$JAR" -d "$W/c" $(find "$F/xe-gia" -name '*.java') 2>&1 | grep -v JAVA_ || true
"$BT/d8" --min-api 28 --lib "$JAR" --output "$W" $(find "$W/c" -name '*.class') 2>&1 | grep -v JAVA_ || true
cp "$1" "$W/test.apk"
# Android chỉ đọc classes.dex, classes2.dex... liền nhau: lấy đúng số kế tiếp để ghép được cả vào APK gốc.
dex=classes$(($(unzip -Z1 "$1" | grep -c '^classes[0-9]*\.dex$') + 1)).dex
mv "$W/classes.dex" "$W/$dex"
(cd "$W" && zip -q test.apk "$dex")
"$BT/zipalign" -f -p 4 "$W/test.apk" "$W/aligned.apk"
"$BT/apksigner" sign --ks "$3" --ks-pass pass:android --ks-key-alias platform --out "$2" "$W/aligned.apk"
rm -rf "$W"
echo "xong: $2"
