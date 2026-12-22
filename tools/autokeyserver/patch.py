#!/usr/bin/env python3
"""Vá AutoKeyServer để chuyển phím MODE / GELLY sang app AutoKey.

Đầu vào: bản AutoKeyServer đã vá cho Coon, lấy từ kho g-e-n-v/coon-hub (kiểm tra SHA-256).
Đầu ra:  AutoKeyServer-va.apk, ký bằng khóa platform (keys/platform.p12).

Cần: ANDROID_HOME (build-tools, platforms), JDK, Maven.
Cách dùng: python3 tools/autokeyserver/patch.py [file_ra.apk]
"""
import hashlib
import os
import pathlib
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import urllib.request
import zipfile

BASE_URL = ("https://github.com/g-e-n-v/coon-hub/releases/download/hub-2026.11.13/"
            "com.flyme.auto.keyserver-2026111301.apk")
BASE_SHA256 = "ee25be338fe0ded4b1a8981d42e44c0d14a17fcff7a72195215b4a6c20ce65aa"
BASE_VERSION = 2026111301
NEW_VERSION = 2026122202
PLATFORM_SHA1 = "27196e386b875e76adf700e7ea84e4c6eee33dfa"

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parent.parent
PKG = "com/flyme/auto/keyserver"


def run(*cmd, **kw):
    subprocess.run([str(c) for c in cmd], check=True, **kw)


def newest(folder):
    """Thư mục phiên bản mới nhất trong build-tools / platforms."""
    def number(p):
        return [int(n) for n in re.findall(r"\d+", p.name)]
    return max((p for p in folder.iterdir() if p.is_dir()), key=number)


def edit(path, pattern, replacement):
    text = path.read_text(encoding="utf-8")
    new, n = re.subn(pattern, lambda m: replacement(m), text, flags=re.S)
    if n != 1:
        sys.exit(f"Không vá được {path.name}: tìm thấy {n} chỗ (cần đúng 1). Bản gốc đã khác.")
    path.write_text(new, encoding="utf-8")


def forward_method(handler, key):
    def build(match):
        if '"app.coon"' not in match.group(0):
            sys.exit(f"{handler}.onDispose không còn gửi cho app.coon. Bản gốc đã khác.")
        cls = f"L{PKG}/handler/{handler}"
        return f""".method public onDispose(Landroid/content/Context;I)V
    .registers 5

    new-instance v0, {cls}Bridge;

    invoke-direct {{v0, p0, p2}}, {cls}Bridge;-><init>({cls};I)V

    const-string v1, "{key}"

    invoke-static {{p1, v1, p2, v0}}, Lvn/cockpit/keyhook/KeyHook;->forward(Landroid/content/Context;Ljava/lang/String;ILandroid/content/BroadcastReceiver;)V

    return-void
.end method"""
    return build


def main():
    out = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "AutoKeyServer-va.apk").resolve()
    out.parent.mkdir(parents=True, exist_ok=True)
    sdk = pathlib.Path(os.environ["ANDROID_HOME"])
    build_tools = newest(sdk / "build-tools")
    android_jar = newest(sdk / "platforms") / "android.jar"
    keystore = ROOT / "keys" / "platform.p12"
    if not keystore.exists():
        sys.exit("Thiếu keys/platform.p12. Chạy: bash tools/tao-khoa-platform.sh tai")

    with tempfile.TemporaryDirectory() as tmp:
        tmp = pathlib.Path(tmp)

        base = tmp / "base.apk"
        if os.environ.get("BASE_APK"):
            shutil.copy(os.environ["BASE_APK"], base)
        else:
            print("Tải AutoKeyServer gốc...")
            urllib.request.urlretrieve(BASE_URL, base)
        got = hashlib.sha256(base.read_bytes()).hexdigest()
        if got != BASE_SHA256:
            sys.exit(f"Sai SHA-256 của APK gốc: {got}")

        run("mvn", "-q", "-B", "-f", HERE / "pom.xml", "dependency:copy-dependencies",
            f"-DoutputDirectory={tmp / 'lib'}")
        tools = str(tmp / "lib" / "*")

        # 1. Biên dịch KeyHook thành một file dex riêng (classes3.dex)
        stubs, hook, dex = tmp / "stubs", tmp / "hook", tmp / "dex"
        for d in (stubs, hook, dex):
            d.mkdir()
        javac = ["javac", "-nowarn", "-encoding", "utf-8", "-source", "8", "-target", "8"]
        run(*javac, "-classpath", android_jar, "-d", stubs, *sorted((HERE / "stubs").rglob("*.java")))
        run(*javac, "-classpath", f"{android_jar}{os.pathsep}{stubs}", "-d", hook,
            *sorted((HERE / "src").rglob("*.java")))
        run(build_tools / "d8", "--min-api", "28", "--lib", android_jar, "--classpath", stubs,
            "--output", dex, *sorted(hook.rglob("*.class")))

        # 2. Sửa 3 chỗ trong classes.dex
        with zipfile.ZipFile(base) as z:
            if "classes3.dex" in z.namelist():
                sys.exit("APK gốc đã có classes3.dex. Bản gốc đã khác.")
            z.extract("classes.dex", tmp)
        smali = tmp / "smali"
        run("java", "-cp", tools, "com.android.tools.smali.baksmali.Main", "d", "-a", "28",
            "-o", smali, tmp / "classes.dex")
        on_dispose = r"\.method public onDispose\(Landroid/content/Context;I\)V.*?\.end method"
        edit(smali / PKG / "handler/ModeKeyHandler.smali", on_dispose, forward_method("ModeKeyHandler", "mode"))
        edit(smali / PKG / "handler/HomeKeyHandler.smali", on_dispose, forward_method("HomeKeyHandler", "home"))
        edit(smali / PKG / "FlymeAutoKeyServerApplication.smali",
             r"invoke-super \{p0\}, Landroid/app/Application;->onCreate\(\)V",
             lambda m: m.group(0) + "\n\n    invoke-static {p0}, "
                       "Lvn/cockpit/keyhook/KeyHook;->init(Landroid/content/Context;)V")
        new_dex = tmp / "classes.new.dex"
        run("java", "-cp", tools, "com.android.tools.smali.smali.Main", "a", "-a", "28",
            "-o", new_dex, smali)

        # 3. Đóng gói lại: thay classes.dex, thêm classes3.dex, tăng versionCode, bỏ chữ ký cũ
        unsigned = tmp / "unsigned.apk"
        with zipfile.ZipFile(base) as src, zipfile.ZipFile(unsigned, "w") as dst:
            for info in src.infolist():
                if re.fullmatch(r"META-INF/(MANIFEST\.MF|[^/]+\.(SF|RSA|DSA|EC))", info.filename):
                    continue
                data = src.read(info)
                if info.filename == "classes.dex":
                    data = new_dex.read_bytes()
                elif info.filename == "AndroidManifest.xml":
                    old = struct.pack("<I", BASE_VERSION)
                    if data.count(old) != 1:
                        sys.exit("Không tìm thấy versionCode trong manifest.")
                    data = data.replace(old, struct.pack("<I", NEW_VERSION))
                dst.writestr(info, data, compress_type=info.compress_type)
            dst.write(dex / "classes.dex", "classes3.dex", compress_type=zipfile.ZIP_DEFLATED)

        aligned = tmp / "aligned.apk"
        run(build_tools / "zipalign", "-p", "-f", "4", unsigned, aligned)
        run(build_tools / "apksigner", "sign", "--ks", keystore, "--ks-type", "pkcs12",
            "--ks-pass", "pass:android", "--ks-key-alias", "platform", "--min-sdk-version", "28",
            "--v2-signing-enabled", "true", "--v3-signing-enabled", "true", "--out", out, aligned)

        certs = subprocess.run([str(build_tools / "apksigner"), "verify", "--print-certs", str(out)],
                               check=True, capture_output=True, text=True).stdout
        if PLATFORM_SHA1 not in certs:
            sys.exit("APK ra không được ký bằng khóa platform đúng.")

    print(f"Xong: {out} (versionCode {NEW_VERSION})")


if __name__ == "__main__":
    main()
