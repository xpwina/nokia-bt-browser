#!/bin/sh
# 诺基亚 S40 端打包脚本 (MIDP 2.0 / CLDC 1.1 + JSR-82)
#
# 关键背景: CLDC 的 KVM 只接受带 StackMap 预校验属性的类文件, 否则手机打开时报
#   java/lang/VerifyError: nokia/browser/NokiaBrowser
# 本脚本用 ProGuard 的 -microedition 模式完成预校验 (无需安装 WTK)。
#
# 依赖:
#   1) JDK 8 (javac -source 1.4 需要旧版 javac; JDK 9+ 已不再支持 source 1.4)
#      通过 JAVA8_HOME 指定, 或自动探测 mise 安装的 temurin-8
#   2) 首次运行会自动从 Maven Central 下载到 .cache/:
#      microemu-midp (MIDP API 编译签名) 与 proguard-base (预校验)
#
# 用法:
#   ./build.sh
#   JAVA8_HOME=/path/to/jdk8 ./build.sh

set -e
cd "$(dirname "$0")"

PROJECT="NokiaBrowser"
CACHE=".cache"

# ---------- 1. 定位 JDK 8 ----------
if [ -n "$JAVA8_HOME" ]; then
  J8="$JAVA8_HOME/bin"
else
  J8=""
  for d in "$HOME/.local/share/mise/installs/java/temurin-8.0.504+1" \
           /usr/lib/jvm/java-8-openjdk-amd64 \
           /usr/lib/jvm/java-1.8.0-openjdk-amd64; do
    if [ -x "$d/bin/javac" ]; then J8="$d/bin"; break; fi
  done
  if [ -z "$J8" ]; then
    J8="$(dirname "$(command -v javac)")"
    echo "!! 未找到 JDK 8, 回退到 $J8 (若为 JDK 9+ 将不支持 -source 1.4)"
  fi
fi
echo "==> JDK: $J8"

# ---------- 2. 准备依赖 ----------
mkdir -p "$CACHE" build/classes build/preverified build/stubs
MIDP_JAR="$CACHE/microemu-midp.jar"
PG_JAR="$CACHE/proguard.jar"

if [ ! -f "$MIDP_JAR" ]; then
  echo "==> 下载 MIDP API (microemu-midp)"
  curl -fsSL -o "$MIDP_JAR" \
    https://repo1.maven.org/maven2/org/microemu/microemu-midp/2.0.4/microemu-midp-2.0.4.jar
fi
if [ ! -f "$PG_JAR" ]; then
  echo "==> 下载 ProGuard (预校验)"
  curl -fsSL -o "$PG_JAR" \
    https://repo1.maven.org/maven2/net/sf/proguard/proguard-base/5.3.3/proguard-base-5.3.3.jar
fi
RT_JAR="$(dirname "$J8")/jre/lib/rt.jar"
[ -f "$RT_JAR" ] || RT_JAR="$(dirname "$J8")/lib/rt.jar"

# ---------- 3. 编译蓝牙桩 (仅编译期用) ----------
echo "==> 编译 JSR-82 桩"
"$J8/javac" -source 1.4 -target 1.4 -encoding UTF-8 -nowarn \
  -d build/stubs $(find tools/stubs -name "*.java") 2>&1 \
  | grep -v -E "obsolete|Xlint|warning" || true

# ---------- 4. 编译 MIDlet ----------
echo "==> 编译 MIDlet 源码"
rm -rf build/classes && mkdir -p build/classes
"$J8/javac" -source 1.4 -target 1.4 -encoding UTF-8 -nowarn \
  -cp "$MIDP_JAR:build/stubs" \
  -d build/classes src/nokia/browser/*.java 2>&1 \
  | grep -v -E "obsolete|Xlint|warning" || true

if [ ! -f build/classes/nokia/browser/NokiaBrowser.class ]; then
  echo "!! 编译失败"; exit 1
fi

# ---------- 5. 打包 (未预校验) ----------
echo "==> 打包 raw jar"
(cd build/classes && "$J8/jar" cfm ../raw.jar ../../MANIFEST.MF nokia)

# ---------- 6. ProGuard 预校验 (写入 StackMap) ----------
echo "==> 预校验 (StackMap)"
# 注意: ProGuard 会以配置文件所在目录为基准解析相对路径, 这里统一用绝对路径
PDIR="$(pwd)"
cat > build/proguard.pro <<EOF
-injars $PDIR/build/raw.jar
-outjars $PDIR/build/preverified.jar
-libraryjars $PDIR/$MIDP_JAR
-libraryjars $PDIR/build/stubs
-libraryjars $RT_JAR
-microedition
-target 1.4
-dontshrink
-dontoptimize
-dontobfuscate
-dontwarn
-dontnote
-keep class nokia.browser.NokiaBrowser { *; }
EOF
"$J8/java" -jar "$PG_JAR" @build/proguard.pro

if [ ! -f build/preverified.jar ]; then
  echo "!! 预校验失败"; exit 1
fi

# ---------- 7. 用正式 MANIFEST 重新打包 ----------
echo "==> 生成最终 jar"
rm -rf build/preverified && mkdir -p build/preverified
(cd build/preverified && unzip -q ../preverified.jar && rm -f META-INF/MANIFEST.MF \
   && "$J8/jar" cfm ../"$PROJECT.jar" ../../MANIFEST.MF nokia)

SIZE=$(wc -c < build/"$PROJECT.jar" | tr -d ' ')

# ---------- 8. 校验 StackMap ----------
SM=$(unzip -p build/"$PROJECT.jar" 'nokia/browser/*.class' 2>/dev/null | grep -c StackMap || true)
echo "==> 含 StackMap 的类: $SM"

# ---------- 9. 同步 jad 的 MIDlet-Jar-Size ----------
python3 - "$SIZE" <<'PY'
import re, sys
size = sys.argv[1]
for p in ['client.jad']:
    s = open(p, encoding='utf-8').read()
    s = re.sub(r'MIDlet-Jar-Size: \d+', 'MIDlet-Jar-Size: ' + size, s)
    open(p, 'w', encoding='utf-8').write(s)
PY

cp build/"$PROJECT.jar" ./"$PROJECT.jar"
echo ""
echo "完成:"
echo "  $PROJECT.jar  ($SIZE 字节)"
echo "  client.jad    (MIDlet-Jar-Size 已同步)"
echo "安装: 两个文件传到手机同一目录, 打开 jad 安装"
