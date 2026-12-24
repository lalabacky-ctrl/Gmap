#!/bin/bash
# Dựng ba bản giả lập để thử tự cập nhật: cu (đang chạy), moi (mới hơn một số), la (cũng mới hơn mà ký bằng khóa lạ).
# Chỉ khác bản thật ở chỗ hỏi: GitHub được thay bằng may-chu.py chạy trên máy này, máy ảo gọi máy này là 10.0.2.2.
# Dùng: build.sh <thư mục ra> <platform.p12>
set -e
R=$(cd "$(dirname "$0")/../../.." && pwd); OUT=$(realpath -m "$1"); KEY=$(realpath "$2")
BAN=$(grep -oP '^NEW_VERSION = \K[0-9]+' "$R/patch.py")
mkdir -p "$OUT"/{cu,moi,la,ca,www/a,www/b}

cd "$OUT/ca" # chứng chỉ https để thử
openssl req -x509 -newkey rsa:2048 -nodes -days 3650 -keyout ca.key -out ca.pem -subj "/CN=AutoKey thu" 2>/dev/null
openssl req -newkey rsa:2048 -nodes -keyout may-chu.key -out may-chu.csr -subj "/CN=10.0.2.2" 2>/dev/null
openssl x509 -req -in may-chu.csr -CA ca.pem -CAkey ca.key -CAcreateserial -days 3650 -out may-chu.pem \
  -extfile <(echo "subjectAltName=IP:10.0.2.2") 2>/dev/null
keytool -genkeypair -keystore la.p12 -storepass android -alias la -keyalg RSA -keysize 2048 -validity 3650 \
  -dname "CN=khoa la" 2>/dev/null

khai() { # thư mục, versionCode
  python3 - "$OUT/$1" "$2" <<'PY'
import hashlib, json, pathlib, sys
apk = pathlib.Path(sys.argv[1], "AutoKey.apk").read_bytes()
pathlib.Path(sys.argv[1], "phien-ban.json").write_text(json.dumps({"versionCode": int(sys.argv[2]), "size": len(apk),
    "sha256": hashlib.sha256(apk).hexdigest(), "news": "Bản để thử."}, ensure_ascii=False), encoding="utf-8")
PY
}

dung() { # thư mục, versionCode
  local w; w=$(mktemp -d)
  cp -r "$R"/{src,stubs,assets,icon,test,patch.py,axml.py,arsc.py,pom.xml} "$w"; mkdir "$w/keys"; cp "$KEY" "$w/keys/platform.p12"
  sed -i "s/^NEW_VERSION = .*/NEW_VERSION = $2/" "$w/patch.py"
  sed -i 's#"https://raw[^"]*"#"https://10.0.2.2:8443/a/"#; s#"https://api[^"]*"#"https://10.0.2.2:8443/b/"#
    s#vn.cockpit.keyhook.NutGia#khong.co#' "$w/src/vn/cockpit/keyhook/Update.java"
  python3 "$w/patch.py" "$OUT/$1/xe.apk" && bash "$w/test/may-ao/build.sh" "$OUT/$1/xe.apk" "$OUT/$1/AutoKey.apk" "$KEY"
  khai "$1" "$2"; rm -rf "$w"
}
dung cu "$BAN" & cu=$!
dung moi $((BAN + 1)); wait $cu
"$ANDROID_HOME/build-tools/34.0.0/apksigner" sign --ks "$OUT/ca/la.p12" --ks-pass pass:android \
  --out "$OUT/la/AutoKey.apk" "$OUT/moi/AutoKey.apk"
khai la $((BAN + 1))
