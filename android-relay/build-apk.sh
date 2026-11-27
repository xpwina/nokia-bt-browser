#!/bin/sh
# 安卓端 APK 打包脚本 (不依赖 Gradle/Android Studio)
#
# 使用 Android SDK 自带工具链手工完成:
#   aapt2 compile/link -> javac -> d8 -> zipalign -> apksigner
#
# 依赖:
#   - Android SDK (platform android-34 + build-tools 34.x)
#     通过 ANDROID_HOME 或 ANDROID_SDK_ROOT 指定
#   - JDK 8+ (用 javac -source/-target 1.8)
#
# 用法:
#   ANDROID_HOME=/path/to/sdk ./build-apk.sh
#   ./build-apk.sh            # 自动从环境变量/常见路径探测 SDK

set -e
cd "$(dirname "$0")"

OUT="../dist"
CACHE=".cache"
APP="app/src/main"

# ---------- 1. 定位 SDK ----------
SDK="${ANDROID_HOME:-$ANDROID_SDK_ROOT}"
if [ -z "$SDK" ]; then
  for d in "$HOME/Android/Sdk" "$HOME/Library/Android/sdk" /opt/android-sdk /usr/local/lib/android/sdk; do
    if [ -d "$d/platforms" ]; then SDK="$d"; break; fi
  done
fi
if [ -z "$SDK" ] || [ ! -d "$SDK/platforms" ]; then
  echo "!! 找不到 Android SDK, 请设置 ANDROID_HOME"; exit 1
fi
echo "==> SDK: $SDK"

# 选最高版本的 build-tools 与 platform
BT=$(ls -d "$SDK"/build-tools/*/ 2>/dev/null | sort -V | tail -1)
BT=${BT%/}
if [ -z "$BT" ] || [ ! -x "$BT/aapt2" ]; then
  echo "!! 需要 build-tools (含 aapt2/d8/zipalign/apksigner)"; exit 1
fi
PLATFORM=$(ls -d "$SDK"/platforms/android-*/ 2>/dev/null | sort -V | tail -1)
PLATFORM=${PLATFORM%/}
AJ="$PLATFORM/android.jar"
echo "==> build-tools: $BT"
echo "==> platform: $PLATFORM"

# ---------- 2. 读取版本号 ----------
GRADLE="app/build.gradle"
VERSION_CODE=$(grep -E 'versionCode' "$GRADLE" | head -1 | tr -dc '0-9')
VERSION_NAME=$(grep -E 'versionName' "$GRADLE" | head -1 | sed -E 's/.*"([^"]+)".*/\1/')
if [ -z "$VERSION_CODE" ] || [ -z "$VERSION_NAME" ]; then
  VERSION_CODE=1
  VERSION_NAME="1.0"
fi
echo "==> 版本: $VERSION_NAME (code $VERSION_CODE)"

# ---------- 3. 资源编译与链接 ----------
mkdir -p "$CACHE" build/apk
# 手工构建需要 manifest 带 package 属性 (AGP 由 namespace 注入)
python3 - "$APP/AndroidManifest.xml" build/apk/AndroidManifest.xml <<'PY'
import sys
src = open(sys.argv[1], encoding='utf-8').read()
src = src.replace('<manifest xmlns:android="http://schemas.android.com/apk/res/android">',
                  '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.nokrelay">', 1)
open(sys.argv[2], 'w', encoding='utf-8').write(src)
PY

echo "==> 编译资源"
"$BT/aapt2" compile --dir "$APP/res" -o build/apk/res.zip
rm -rf build/apk/gen && mkdir -p build/apk/gen
"$BT/aapt2" link -o build/apk/unsigned.apk \
  -I "$AJ" --manifest build/apk/AndroidManifest.xml -R build/apk/res.zip \
  --java build/apk/gen \
  --min-sdk-version 21 --target-sdk-version 34 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  --auto-add-overlay

# ---------- 4. 编译 Java -> dex ----------
echo "==> 编译 Java"
rm -rf build/apk/classes build/apk/dex && mkdir -p build/apk/classes build/apk/dex
javac -source 1.8 -target 1.8 -encoding UTF-8 -nowarn -bootclasspath "$AJ" \
  -d build/apk/classes \
  build/apk/gen/com/nokrelay/R.java $(find "$APP/java" -name "*.java") 2>&1 \
  | grep -v -E "bootstrap|warning|[Nn]ote:" || true

if [ ! -f build/apk/classes/com/nokrelay/MainActivity.class ]; then
  echo "!! 编译失败 (缺 MainActivity.class)"; exit 1
fi

echo "==> dex"
"$BT/d8" --release --min-api 21 --lib "$AJ" --output build/apk/dex \
  $(find build/apk/classes -name "*.class")
(cd build/apk && zip -q -j unsigned.apk dex/classes.dex)

# ---------- 5. 签名 ----------
KS="$CACHE/debug.keystore"
if [ ! -f "$KS" ]; then
  echo "==> 生成 debug 签名证书"
  keytool -genkeypair -keystore "$KS" -storepass android -alias androiddebugkey \
    -keypass android -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" > /dev/null 2>&1
fi

echo "==> 对齐与签名"
mkdir -p "$OUT"
"$BT/zipalign" -f 4 build/apk/unsigned.apk build/apk/aligned.apk
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --min-sdk-version 21 --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out "$OUT/nokia-relay-debug.apk" build/apk/aligned.apk
"$BT/apksigner" verify --min-sdk-version 21 "$OUT/nokia-relay-debug.apk"

SIZE=$(wc -c < "$OUT/nokia-relay-debug.apk" | tr -d ' ')
echo ""
echo "完成: $OUT/nokia-relay-debug.apk ($SIZE 字节, v$VERSION_NAME)"
