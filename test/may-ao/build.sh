#!/bin/bash
# Ghép xe giả và bảng nút giả vào AutoKey.apk (chỉ để thử trên máy ảo, giả lập):
# build.sh <AutoKey.apk> <file_ra.apk> <platform.p12>
set -e
F=$(cd "$(dirname "$0")" && pwd)
BT=$ANDROID_HOME/build-tools/34.0.0
JAR=$ANDROID_HOME/platforms/android-34/android.jar
W=$(mktemp -d)
javac -nowarn -parameters -encoding utf-8 -source 8 -target 8 -cp "$JAR" -implicit:none \
  -sourcepath "$F/khai-bao:$F/../../src:$F/../../stubs" -d "$W/c" $(find "$F/xe-gia" -name '*.java') 2>&1 | grep -v JAVA_ || true
"$BT/d8" --min-api 28 --lib "$JAR" --output "$W" $(find "$W/c" -name '*.class') 2>&1 | grep -v JAVA_ || true
cp "$1" "$W/test.apk"
# Android chỉ đọc classes.dex, classes2.dex... liền nhau: lấy đúng số kế tiếp để ghép được cả vào APK gốc.
dex=classes$(($(unzip -Z1 "$1" | grep -c '^classes[0-9]*\.dex$') + 1)).dex
mv "$W/classes.dex" "$W/$dex"
# Đổi tên icon để khỏi nhầm với bản cài lên xe, và cho tự chạy lúc máy lên như trên xe. APK gốc thì để nguyên.
unzip -q "$1" AndroidManifest.xml -d "$W"
PYTHONPATH="$F/../.." python3 - "$W/AndroidManifest.xml" <<'EOF'
import pathlib
import sys

import axml

path = pathlib.Path(sys.argv[1])
manifest = axml.Manifest(path.read_bytes())
if "AutoKey" in manifest.strings:
    manifest.strings[manifest.strings.index("AutoKey")] = "AutoKey giả lập"
    manifest.add_receiver("vn.cockpit.keyhook.MayLen", "android.intent.action.BOOT_COMPLETED", ":autokey")
path.write_bytes(manifest.build())
EOF
(cd "$W" && zip -q test.apk "$dex" AndroidManifest.xml)
"$BT/zipalign" -f -p 4 "$W/test.apk" "$W/aligned.apk"
"$BT/apksigner" sign --ks "$3" --ks-pass pass:android --ks-key-alias platform --out "$2" "$W/aligned.apk"
rm -rf "$W"
echo "xong: $2"
