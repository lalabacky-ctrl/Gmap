#!/usr/bin/env python3
"""Vá AutoKeyServer: gán nút MODE / GELLY bấm 1/2/3 lần, nút nhạc điều khiển thẳng app đang phát, thêm màn hình "AutoKey".

Đầu vào: bản AutoKeyServer đã vá cho Coon, lấy từ kho g-e-n-v/coon-hub (kiểm tra SHA-256).
Đầu ra:  AutoKey.apk (vẫn là com.flyme.auto.keyserver), ký bằng khóa platform (keys/platform.p12).
         phien-ban.json nằm cạnh nó: tờ khai để app trên xe biết có bản mới mà tự tải.

Cần: ANDROID_HOME (build-tools, platforms), JDK, Maven.
Cách dùng: python3 patch.py [file_ra.apk]
"""
import hashlib
import json
import os
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.request
import zipfile

import arsc
import axml

BASE_URL = ("https://github.com/g-e-n-v/coon-hub/releases/download/hub-2026.11.13/"
            "com.flyme.auto.keyserver-2026111301.apk")
BASE_SHA256 = "ee25be338fe0ded4b1a8981d42e44c0d14a17fcff7a72195215b4a6c20ce65aa"
BASE_VERSION = 2026111301
NEW_VERSION = 2026122901
# Bản này có gì mới: hiện trong hộp "Cập nhật" trên xe.
NEWS = "Gán được thêm nút trò chuyện trên vô lăng: chạm ô mới ngay dưới hình vô lăng để chọn app."
PLATFORM_SHA1 = "27196e386b875e76adf700e7ea84e4c6eee33dfa"

HERE = pathlib.Path(__file__).resolve().parent
PKG = "com/flyme/auto/keyserver"
HOOK = "Lvn/cockpit/keyhook/KeyHook;"
MEDIA = "Lvn/cockpit/keyhook/MediaKeys;"
# Chỗ các nút nhạc gọi trung tâm nhạc của xe: lớp, hàm, số lần gọi.
CENTER = f"L{PKG}/interf/IMediaCenterManager;"
MEDIA_CALLS = [("RightKeyHandler", "playNext", "V", 2),
               ("LeftKeyHandler", "playPrevious", "V", 2),
               ("RightKeyHandler$onPress$1", "playFastForward", "V", 1),
               ("LeftKeyHandler$onPress$1", "playFastRewind", "V", 1),
               ("ConfirmKeyHandler", "getPlayState", "Ljava/lang/Integer;", 1)]
SCREEN = "vn.cockpit.keyhook.SettingsActivity"
WAKE = "vn.cockpit.keyhook.WakeReceiver"
UPDATE = "vn.cockpit.keyhook.UpdateJob"
# Icon của APK gốc: mipmap (0x7f0c) mục 0 và 1 (vuông, tròn), mỗi mục 5 cỡ ảnh.
ICON_TYPE, ICON_ENTRIES = 0x0C, (0, 1)
ICON_IMAGES = ["res/YB.webp", "res/2-.webp", "res/pY.webp", "res/Vd.webp", "res/xC.webp",
               "res/co.webp", "res/3c.webp", "res/iP.webp", "res/7E.webp", "res/iN.webp"]
ICON_FILE = "res/autokey_icon.xml"


def run(*cmd, **kw):
    subprocess.run([str(c) for c in cmd], check=True, **kw)


def download(what, action):
    """Chạy một bước tải, mạng chập chờn thì thử lại vài lần."""
    print(f"Tải {what}...", flush=True)
    for wait in (10, 30, None):
        try:
            return action()
        except (OSError, subprocess.CalledProcessError) as e:
            if wait is None:
                sys.exit(f"Không tải được {what}: {e}")
            print(f"Lỗi, thử lại sau {wait} giây: {e}", flush=True)
            time.sleep(wait)


def newest(folder):
    """Thư mục phiên bản mới nhất trong build-tools / platforms."""
    def number(p):
        return [int(n) for n in re.findall(r"\d+", p.name)]
    return max((p for p in folder.iterdir() if p.is_dir()), key=number)


def edit(path, pattern, replacement, count=1):
    text = path.read_text(encoding="utf-8")
    new, n = re.subn(pattern, lambda m: replacement(m), text, flags=re.S)
    if n != count:
        sys.exit(f"Không vá được {path.name}: tìm thấy {n} chỗ (cần đúng {count}). Bản gốc đã khác.")
    path.write_text(new, encoding="utf-8")


def claim_method(handler, key, coon=True):
    """
    onDispose mới: hỏi KeyHook trước, chưa gán gì thì làm đúng việc mặc định.

    coon: onDispose cũ chỉ gửi phím sang app.coon, bỏ đi được. Không thì đó là mã gốc của xe, đổi tên để giữ lại.
    """
    def build(match):
        old = match.group(0)
        if ('"app.coon"' in old) != coon:
            sys.exit(f"{handler}.onDispose không như dự tính. Bản gốc đã khác.")
        cls = f"L{PKG}/handler/{handler};"
        keep = "" if coon else old.replace("onDispose(", "onDisposeDefault(", 1) + "\n\n"
        return keep + f""".method public onDispose(Landroid/content/Context;I)V
    .registers 4

    const-string v0, "{key}"

    invoke-static {{p1, v0, p2}}, {HOOK}->claim(Landroid/content/Context;Ljava/lang/String;I)Z

    move-result v0

    if-nez v0, :handled

    invoke-virtual {{p0, p1, p2}}, {cls}->onDisposeDefault(Landroid/content/Context;I)V

    :handled
    return-void
.end method"""
    return build


def compile_icon(build_tools, android_jar, tmp):
    """Biên dịch icon/icon.xml sang dạng XML nhị phân mà Android đọc được."""
    res = tmp / "icon-res" / "drawable"
    res.mkdir(parents=True)
    shutil.copy(HERE / "icon" / "icon.xml", res / "icon.xml")
    manifest = tmp / "AndroidManifest.xml"  # aapt chỉ nhận đúng tên này
    manifest.write_text('<manifest xmlns:android="http://schemas.android.com/apk/res/android" '
                        'package="vn.cockpit.icon"><uses-sdk android:minSdkVersion="28"/></manifest>')
    package = tmp / "icon.apk"
    run(build_tools / "aapt", "package", "-f", "-M", manifest, "-S", res.parent, "-I", android_jar, "-F", package)
    with zipfile.ZipFile(package) as z:
        return z.read("res/drawable/icon.xml")


def main():
    out = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "AutoKey.apk").resolve()
    out.parent.mkdir(parents=True, exist_ok=True)
    sdk = pathlib.Path(os.environ["ANDROID_HOME"])
    build_tools = newest(sdk / "build-tools")
    android_jar = newest(sdk / "platforms") / "android.jar"
    keystore = HERE / "keys" / "platform.p12"
    if not keystore.exists():
        sys.exit("Thiếu keys/platform.p12. Chạy: bash tools/tao-khoa-platform.sh tai")

    with tempfile.TemporaryDirectory() as tmp:
        tmp = pathlib.Path(tmp)

        base = tmp / "base.apk"
        if os.environ.get("BASE_APK"):
            shutil.copy(os.environ["BASE_APK"], base)
        else:
            download("AutoKeyServer gốc", lambda: urllib.request.urlretrieve(BASE_URL, base))
        got = hashlib.sha256(base.read_bytes()).hexdigest()
        if got != BASE_SHA256:
            sys.exit(f"Sai SHA-256 của APK gốc: {got}")

        # Ghi rõ phiên bản plugin để khỏi phải tra mục lục của Maven, -U để lần thử lại tải lại thật.
        download("smali", lambda: run(
            "mvn", "-q", "-B", "-U", "-f", HERE / "pom.xml",
            "org.apache.maven.plugins:maven-dependency-plugin:3.7.0:copy-dependencies",
            f"-DoutputDirectory={tmp / 'lib'}"))
        tools = str(tmp / "lib" / "*")

        # 1. Biên dịch KeyHook thành một file dex riêng (classes3.dex)
        stubs, hook, dex = tmp / "stubs", tmp / "hook", tmp / "dex"
        for d in (stubs, hook, dex):
            d.mkdir()
        # -parameters: tránh lỗi d8 bản cũ với lớp ẩn danh do JDK mới biên dịch
        javac = ["javac", "-nowarn", "-parameters", "-encoding", "utf-8", "-source", "8", "-target", "8"]
        run(*javac, "-classpath", android_jar, "-d", stubs, *sorted((HERE / "stubs").rglob("*.java")))
        run(*javac, "-classpath", f"{android_jar}{os.pathsep}{stubs}", "-d", hook,
            *sorted((HERE / "src").rglob("*.java")))
        run(build_tools / "d8", "--min-api", "28", "--lib", android_jar, "--classpath", stubs,
            "--output", dex, *sorted(hook.rglob("*.class")))

        # 2. Sửa vài chỗ trong classes.dex: lúc khởi động, nút MODE / GELLY / trò chuyện, nút nhạc
        with zipfile.ZipFile(base) as z:
            if "classes3.dex" in z.namelist():
                sys.exit("APK gốc đã có classes3.dex. Bản gốc đã khác.")
            z.extract("classes.dex", tmp)
        smali = tmp / "smali"
        run("java", "-cp", tools, "com.android.tools.smali.baksmali.Main", "d", "-a", "28",
            "-o", smali, tmp / "classes.dex")
        on_dispose = r"\.method public onDispose\(Landroid/content/Context;I\)V.*?\.end method"
        edit(smali / PKG / "handler/ModeKeyHandler.smali", on_dispose, claim_method("ModeKeyHandler", "mode"))
        edit(smali / PKG / "handler/HomeKeyHandler.smali", on_dispose, claim_method("HomeKeyHandler", "home"))
        voice = smali / PKG / "handler/VoiceKeyHandler.smali"
        edit(voice, on_dispose, claim_method("VoiceKeyHandler", "voice", coon=False))
        # Việc xe làm khi giữ lâu nút trò chuyện (gọi trợ lý của CarPlay / Android Auto): mở cửa cho KeyHook gọi được.
        edit(voice, r"\.method private final handleLongPress\(Landroid/content/Context;Z\)V",
             lambda m: m.group(0).replace("private", "public"))
        edit(voice, rf"invoke-direct (\{{\w+, \w+, \w+\}}), L{PKG}/handler/VoiceKeyHandler;->handleLongPress\(",
             lambda m: m.group(0).replace("invoke-direct", "invoke-virtual"))
        edit(smali / PKG / "FlymeAutoKeyServerApplication.smali",
             r"invoke-super \{p0\}, Landroid/app/Application;->onCreate\(\)V",
             lambda m: m.group(0) + f"""

    invoke-static {{p0}}, {HOOK}->init(Landroid/content/Context;)Z

    move-result v0

    if-eqz v0, :autokey_keys

    return-void

    :autokey_keys""")
        # Nút nhạc: gọi hàm cùng tên của MediaKeys, app đang phát không nhận thì nó gọi lại trung tâm nhạc của xe.
        for handler, method, result, count in MEDIA_CALLS:
            edit(smali / PKG / f"handler/{handler}.smali",
                 rf"invoke-interface (\{{\w+\}}), {re.escape(f'{CENTER}->{method}(){result}')}",
                 lambda m: f"invoke-static {m.group(1)}, {MEDIA}->{method}({CENTER}){result}", count)
        edit(smali / PKG / "entity/AutoMediaControlCallback.smali",
             r"(\.method public onPlaybackStateChanged\((Lecarx/[\w/]+/PlaybackState;)\)V(?:(?!\.end method).)*?)return-void",
             lambda m: f"{m.group(1)}invoke-static {{p1}}, {MEDIA}->carState({m.group(2)})V\n\n    return-void")
        new_dex = tmp / "classes.new.dex"
        run("java", "-cp", tools, "com.android.tools.smali.smali.Main", "a", "-a", "28",
            "-o", new_dex, smali)

        # 3. Đóng gói lại: thay classes.dex, thêm classes3.dex, icon và ảnh vô lăng, sửa manifest, bỏ chữ ký cũ.
        # Bản gốc để hai file mã .dex không nén (11,5 MB): nén lại thì file nhẹ hơn nửa, mã vẫn y nguyên.
        icon = compile_icon(build_tools, android_jar, tmp)
        unsigned = tmp / "unsigned.apk"
        with zipfile.ZipFile(base) as src, zipfile.ZipFile(unsigned, "w") as dst:
            for info in src.infolist():
                if re.fullmatch(r"META-INF/(MANIFEST\.MF|[^/]+\.(SF|RSA|DSA|EC))", info.filename):
                    continue
                data = src.read(info)
                if info.filename == "classes.dex":
                    data = new_dex.read_bytes()
                elif info.filename == "AndroidManifest.xml":
                    manifest = axml.Manifest(data)
                    manifest.set_int("manifest", "versionCode", BASE_VERSION, NEW_VERSION)
                    manifest.add_launcher_activity(SCREEN, "AutoKey", ":autokey")
                    manifest.add_receiver(WAKE, ["android.intent.action.BOOT_COMPLETED",
                                                 "android.intent.action.MY_PACKAGE_REPLACED"], ":autokey")
                    manifest.add_job(UPDATE, ":autokey")
                    manifest.add_permission("android.permission.INTERNET")
                    data = manifest.build()
                elif info.filename == "resources.arsc":
                    data = arsc.repoint(data, ICON_IMAGES, ICON_FILE, ICON_TYPE, ICON_ENTRIES)
                kind = zipfile.ZIP_DEFLATED if info.filename.endswith(".dex") else info.compress_type
                dst.writestr(info, data, compress_type=kind, compresslevel=9)
            dst.write(dex / "classes.dex", "classes3.dex", compress_type=zipfile.ZIP_DEFLATED, compresslevel=9)
            dst.writestr(ICON_FILE, icon, compress_type=zipfile.ZIP_DEFLATED)
            dst.write(HERE / "assets" / "wheel.webp", "assets/autokey/wheel.webp", compress_type=zipfile.ZIP_STORED)

        aligned = tmp / "aligned.apk"
        run(build_tools / "zipalign", "-p", "-f", "4", unsigned, aligned)
        run(build_tools / "apksigner", "sign", "--ks", keystore, "--ks-type", "pkcs12",
            "--ks-pass", "pass:android", "--ks-key-alias", "platform", "--min-sdk-version", "28",
            "--v2-signing-enabled", "true", "--v3-signing-enabled", "true", "--out", out, aligned)

        certs = subprocess.run([str(build_tools / "apksigner"), "verify", "--print-certs", str(out)],
                               check=True, capture_output=True, text=True).stdout
        if PLATFORM_SHA1 not in certs:
            sys.exit("APK ra không được ký bằng khóa platform đúng.")
        badging = subprocess.run([str(build_tools / "aapt"), "dump", "badging", str(out)],
                                 check=True, capture_output=True, text=True).stdout
        if f"launchable-activity: name='{SCREEN}'" not in badging:
            sys.exit("APK ra không có màn hình AutoKey.")

    apk = out.read_bytes()
    out.with_name("phien-ban.json").write_text(json.dumps({
        "versionCode": NEW_VERSION, "size": len(apk), "sha256": hashlib.sha256(apk).hexdigest(), "news": NEWS,
    }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    print(f"Xong: {out} (versionCode {NEW_VERSION})")


if __name__ == "__main__":
    main()
