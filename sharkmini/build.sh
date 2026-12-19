#!/system/bin/sh
# Manual (no-gradle) APK build for Shark Mini.
#
# Requirements:
#   - JDK: javac, jar, keytool
#   - Android SDK build-tools: aapt2, d8, apksigner (on PATH or under ANDROID_HOME)
#   - A platform android.jar (API 33 recommended, API 24+ works)
#   - zip
#
# The platform jar is taken from $ANDROID_JAR, ./android.jar, or the Android SDK
# (ANDROID_HOME / ANDROID_SDK_ROOT) automatically. Build-tools are added to PATH
# automatically when found in the SDK.
set -eu
HERE="$(cd "$(dirname "$0")" && pwd)"
cd "$HERE"

# Optional workspace helper: if this project sits next to the local toolchain/
# folder, let its env.sh provide javac/d8/aapt2/apksigner/zip.
if [ -f ../toolchain/env.sh ] && [ -z "${ANDROID_JAR:-}" ]; then
    # shellcheck disable=SC1091
    . ../toolchain/env.sh
fi

SDK=""
if [ -n "${ANDROID_JAR:-}" ]; then
    SDK="$ANDROID_JAR"
elif [ -f android.jar ]; then
    SDK="$HERE/android.jar"
else
    for root in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "$HOME/Android/Sdk" /opt/android-sdk /usr/lib/android-sdk; do
        [ -n "$root" ] || continue
        for api in 33 34 35 32 31 30 29 28 27 26 25 24; do
            if [ -f "$root/platforms/android-$api/android.jar" ]; then
                SDK="$root/platforms/android-$api/android.jar"
                break 2
            fi
        done
        # Fall back to any installed platform.
        for jar in "$root"/platforms/android-*/android.jar; do
            if [ -f "$jar" ]; then
                SDK="$jar"
                break 2
            fi
        done
    done
fi

if [ -z "$SDK" ] || [ ! -f "$SDK" ]; then
    echo "error: android.jar not found." >&2
    echo "Set ANDROID_JAR=/path/to/platforms/android-33/android.jar and retry." >&2
    exit 1
fi

# Add Android build-tools to PATH if aapt2 is not already available.
if ! command -v aapt2 >/dev/null 2>&1; then
    for root in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "$HOME/Android/Sdk" /opt/android-sdk /usr/lib/android-sdk; do
        [ -n "$root" ] || continue
        bt="$(ls -d "$root"/build-tools/* 2>/dev/null | sort -V | tail -n 1 || true)"
        if [ -n "$bt" ] && [ -x "$bt/aapt2" ]; then
            PATH="$bt:$PATH"
            export PATH
            break
        fi
    done
fi

for tool in javac jar keytool aapt2 d8 apksigner zip; do
    if ! command -v "$tool" >/dev/null 2>&1; then
        echo "error: required tool '$tool' not found on PATH." >&2
        exit 1
    fi
done

OUT=build

echo "[1/6] aapt2 link"
rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/dex"
aapt2 link -o "$OUT/base.apk" \
    --manifest AndroidManifest.xml \
    -I "$SDK" \
    --min-sdk-version 24 --target-sdk-version 33 \
    --version-code 2 --version-name 1.1

echo "[2/6] javac"
find src -name '*.java' > "$OUT/sources.txt"
javac -source 8 -target 8 -encoding UTF-8 -nowarn \
    -classpath "$SDK:libs/api.jar:libs/aidl.jar:libs/shared.jar:libs/provider.jar:libs/annotation.jar" \
    -d "$OUT/classes" @"$OUT/sources.txt"

echo "[3/6] d8 (classes + shizuku sdk)"
( cd "$OUT/classes" && jar cf "$OLDPWD/$OUT/app.jar" . )
d8 --lib "$SDK" --min-api 24 --output "$OUT/dex" \
    "$OUT/app.jar" libs/api.jar libs/aidl.jar libs/shared.jar libs/provider.jar libs/annotation.jar

echo "[4/6] package apk"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
( cd "$OUT/dex" && zip -q "$OLDPWD/$OUT/unsigned.apk" classes.dex )
zip -q "$OUT/unsigned.apk" lib/arm64-v8a/libk66127.so

echo "[5/6] keystore"
if [ ! -f debug.keystore ]; then
    keytool -genkeypair -keystore debug.keystore -alias androiddebugkey \
        -storepass android -keypass android -keyalg RSA -keysize 2048 \
        -validity 10000 -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi

echo "[6/6] sign"
apksigner sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android \
    --out "$OUT/SharkMini.apk" "$OUT/unsigned.apk"
apksigner verify --print-certs "$OUT/SharkMini.apk" | head -4
echo "OK -> $OUT/SharkMini.apk"
