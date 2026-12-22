#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
一键构建签名 APK（署名：知遥 / ZhiYao）

依赖本机 Android SDK + JDK，无需 Gradle / 外网下载：
  aapt2 compile -> aapt2 link -> javac -> d8 -> zipalign -> apksigner

说明：Windows 版 aapt2.exe 对非 ASCII 路径支持不佳，因此先把源码暂存到
纯 ASCII 临时目录构建，再把成品 APK 拷回 dist-zhiyao/。

可用环境变量覆盖：
  ANDROID_HOME / ANDROID_SDK_ROOT、JAVA_HOME、ANDROID_BUILD_TOOLS、ANDROID_PLATFORM
"""
import glob
import os
import shutil
import subprocess
import sys
import tempfile
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
APP = os.path.join(ROOT, "app", "src", "main")
DIST = os.path.join(ROOT, "dist-zhiyao")

SDK = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or r"D:\Android\Sdk"
JAVA = os.environ.get("JAVA_HOME") or r"D:\Android\JDK21"
BT_VER = os.environ.get("ANDROID_BUILD_TOOLS") or "37.0.0"
PLATFORM = os.environ.get("ANDROID_PLATFORM") or "android-35"

BT = os.path.join(SDK, "build-tools", BT_VER)
ANDROID_JAR = os.path.join(SDK, "platforms", PLATFORM, "android.jar")
APK_NAME = "QishuiMusicHelper-v1.1.0-ZhiYao.apk"
FINAL_APK = os.path.join(DIST, APK_NAME)
# 固定本地签名证书（不入库），保证后续重建仍可覆盖安装
KEYSTORE = os.path.join(ROOT, "tools", "zhiyao-release.jks")
STOREPASS = "zhiyao123"
ALIAS = "zhiyao"


def run(cmd, desc, cwd):
    print("\n==> " + desc)
    print("    " + " ".join(cmd))
    if cmd[0].lower().endswith(".bat"):
        cmd = ["cmd", "/c"] + cmd
    env = os.environ.copy()
    env["JAVA_HOME"] = JAVA
    env["PATH"] = os.path.join(JAVA, "bin") + os.pathsep + env.get("PATH", "")
    p = subprocess.run(cmd, cwd=cwd, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                       text=True, encoding="utf-8", errors="replace")
    out = p.stdout.strip()
    if out:
        print(out if len(out) < 6000 else out[-6000:])
    if p.returncode != 0:
        raise RuntimeError("失败：" + desc + "（exit " + str(p.returncode) + "）")


def main():
    for path in (SDK, JAVA, BT, ANDROID_JAR, APP):
        if not os.path.exists(path):
            raise SystemExit("缺少构建依赖：" + path)
    aapt2 = os.path.join(BT, "aapt2.exe")
    d8 = os.path.join(BT, "d8.bat")
    zipalign = os.path.join(BT, "zipalign.exe")
    apksigner = os.path.join(BT, "apksigner.bat")
    aapt = os.path.join(BT, "aapt.exe")
    javac = os.path.join(JAVA, "bin", "javac.exe")
    keytool = os.path.join(JAVA, "bin", "keytool.exe")

    # 纯 ASCII 暂存目录，规避 aapt2 非 ASCII 路径问题
    stage = tempfile.mkdtemp(prefix="qishui_zhiyao_")
    print("构建暂存目录：" + stage)
    staged_app = os.path.join(stage, "app")
    shutil.copytree(APP, staged_app)
    build = os.path.join(stage, "build")
    os.makedirs(build, exist_ok=True)
    gen = os.path.join(build, "gen")
    classes = os.path.join(build, "classes")
    dexdir = os.path.join(build, "dex")
    for d in (gen, classes, dexdir):
        os.makedirs(d, exist_ok=True)

    flata = os.path.join(build, "res.flata")
    base_apk = os.path.join(build, "base.apk")
    unsigned = os.path.join(build, "unsigned.apk")
    aligned = os.path.join(build, "aligned.apk")
    staged_apk = os.path.join(build, "final.apk")
    keystore = KEYSTORE

    # 1) 编译资源
    run([aapt2, "compile", "--dir", os.path.join(staged_app, "res"), "-o", flata], "aapt2 compile", stage)

    # 2) 链接资源 + 生成 R.java
    run([aapt2, "link", "-o", base_apk, "-I", ANDROID_JAR,
         "--manifest", os.path.join(staged_app, "AndroidManifest.xml"),
         "--java", gen, "--min-sdk-version", "24", "--target-sdk-version", "35",
         "--version-code", "2", "--version-name", "1.1.0", flata], "aapt2 link", stage)

    # 3) javac
    java_files = glob.glob(os.path.join(staged_app, "java", "**", "*.java"), recursive=True)
    java_files += glob.glob(os.path.join(gen, "**", "*.java"), recursive=True)
    run([javac, "-source", "8", "-target", "8", "-encoding", "UTF-8",
         "-bootclasspath", ANDROID_JAR, "-classpath", ANDROID_JAR,
         "-d", classes] + java_files, "javac", stage)

    # 4) d8 -> classes.dex
    class_files = glob.glob(os.path.join(classes, "**", "*.class"), recursive=True)
    run([d8, "--min-api", "24", "--output", dexdir] + class_files, "d8 dex", stage)

    dex = os.path.join(dexdir, "classes.dex")
    if not os.path.exists(dex):
        raise SystemExit("d8 未产出 classes.dex")

    # 5) 合并 base.apk + classes.dex
    with zipfile.ZipFile(base_apk, "r") as zin, zipfile.ZipFile(unsigned, "w") as zout:
        for item in zin.infolist():
            data = zin.read(item.filename)
            zi = zipfile.ZipInfo(item.filename, date_time=item.date_time)
            # Android 11+ 要求 resources.arsc 未压缩且 4 字节对齐
            if item.filename in ("AndroidManifest.xml", "resources.arsc") or item.filename.endswith(".png"):
                zi.compress_type = zipfile.ZIP_STORED
            else:
                zi.compress_type = item.compress_type
            zi.external_attr = item.external_attr
            zout.writestr(zi, data)
        zout.write(dex, "classes.dex", compress_type=zipfile.ZIP_STORED)

    # 6) 对齐
    run([zipalign, "-f", "-p", "4", unsigned, aligned], "zipalign", stage)

    # 7) 签名密钥（已存在则复用，保证覆盖安装签名一致）
    if not os.path.exists(keystore):
        run([keytool, "-genkeypair", "-v", "-keystore", keystore,
             "-storepass", STOREPASS, "-keypass", STOREPASS,
             "-alias", ALIAS, "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
             "-dname", "CN=ZhiYao, OU=ZhiYao, O=ZhiYao, L=China, ST=China, C=CN"], "keytool 生成签名证书", stage)

    # 8) 签名
    run([apksigner, "sign", "--ks", keystore, "--ks-key-alias", ALIAS,
         "--ks-pass", "pass:" + STOREPASS, "--key-pass", "pass:" + STOREPASS,
         "--v1-signing-enabled", "true", "--v2-signing-enabled", "true",
         "--out", staged_apk, aligned], "apksigner", stage)

    # 9) 校验
    run([apksigner, "verify", "--verbose", "--print-certs", staged_apk], "apksigner verify", stage)
    run([aapt, "dump", "badging", staged_apk], "aapt dump badging", stage)

    os.makedirs(DIST, exist_ok=True)
    shutil.copyfile(staged_apk, FINAL_APK)
    size = os.path.getsize(FINAL_APK)
    print("\n构建完成：%s（%d bytes / %.1f KB）" % (FINAL_APK, size, size / 1024.0))
    shutil.rmtree(stage, ignore_errors=True)


if __name__ == "__main__":
    try:
        main()
    except Exception as e:
        print("\n[ERROR] " + str(e), file=sys.stderr)
        sys.exit(1)
