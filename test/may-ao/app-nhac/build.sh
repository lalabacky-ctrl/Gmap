#!/bin/bash
# Dựng app nhạc giả (chỉ để thử trên máy ảo): build.sh <thư mục ra> <platform.p12>
# Ra hai file cùng mã: app người dùng cài thêm (test.youtube) và app theo xe (com.flyme.auto.testmusic).
set -e
F=$(cd "$(dirname "$0")" && pwd)
BT=$ANDROID_HOME/build-tools/34.0.0
JAR=$ANDROID_HOME/platforms/android-34/android.jar
W=$(mktemp -d)
javac -nowarn -parameters -encoding utf-8 -source 8 -target 8 -cp "$JAR" -d "$W/c" "$F/test/nhac/Player.java" 2>&1 | grep -v JAVA_ || true
"$BT/d8" --min-api 28 --lib "$JAR" --output "$W" $(find "$W/c" -name '*.class') 2>&1 | grep -v JAVA_ || true
mkdir -p "$1"
for goi in test.youtube com.flyme.auto.testmusic; do
  "$BT/aapt" package -f -M "$F/AndroidManifest.xml" -I "$JAR" --rename-manifest-package $goi -F "$W/$goi.apk"
  (cd "$W" && zip -q $goi.apk classes.dex)
  "$BT/apksigner" sign --ks "$2" --ks-pass pass:android --ks-key-alias platform --out "$1/$goi.apk" "$W/$goi.apk"
done
rm -rf "$W"
echo "xong: $1/test.youtube.apk, $1/com.flyme.auto.testmusic.apk"
