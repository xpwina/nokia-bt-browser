#!/bin/sh
# 生成自签名 MIDlet 安装包 (用于 MTK 等按"权限域"管控 JSR-82 的机型)
#
# 原理:
#   - 未签名的 MIDlet 落在 untrusted 域, 部分机型不对其暴露 javax.bluetooth.*
#   - 用自签名证书签名后进入第三方域, 可能获取可选包访问权
#
# 产出 (dist/signed/):
#   NokiaBrowser.jar  已签名的 jar (SHA1 摘要, 兼容老机型)
#   client.jad        含证书链与 MIDlet-Jar-RSA-SHA1 的签名版描述文件
#
# 用法: ./sign.sh

set -e
cd "$(dirname "$0")"

J8="${JAVA8_HOME:-/root/.local/share/mise/installs/java/temurin-8.0.504+1}/bin"
PASS="nokrelay"
KS=".cache/sign.keystore"
ALIAS="nokrelay"
OUT="../dist/signed"

# ---------- 1. 先构建未签名 jar ----------
./build.sh > /dev/null
cp NokiaBrowser.jar .cache/unsigned-base.jar

# ---------- 2. 准备自签名证书 (RSA1024 + SHA1, 老机型兼容性最好) ----------
mkdir -p .cache "$OUT"
if [ ! -f "$KS" ]; then
  echo "==> 生成自签名证书"
  "$J8/keytool" -genkeypair -keystore "$KS" -storepass "$PASS" -keypass "$PASS" \
    -alias "$ALIAS" -keyalg RSA -keysize 1024 -sigalg SHA1withRSA -validity 10000 \
    -dname "CN=NokiaBrowser Relay,O=nokrelay,C=CN" > /dev/null 2>&1
fi

# ---------- 3. 签名 jar ----------
echo "==> 签名 jar (SHA1)"
cp .cache/unsigned-base.jar "$OUT/NokiaBrowser.jar"
"$J8/jarsigner" -keystore "$KS" -storepass "$PASS" -keypass "$PASS" \
  -sigalg SHA1withRSA -digestalg SHA1 \
  "$OUT/NokiaBrowser.jar" "$ALIAS" > /dev/null

# ---------- 4. 导出证书 ----------
"$J8/keytool" -exportcert -rfc -alias "$ALIAS" -keystore "$KS" -storepass "$PASS" \
  -file .cache/cert.pem > /dev/null
CERT_B64=$(openssl x509 -in .cache/cert.pem -outform DER | base64 -w 0)

# ---------- 5. 用私钥对最终 jar 计算 RSA-SHA1 签名 (写入 JAD) ----------
# 密钥库 -> PKCS12 -> PEM 私钥
"$J8/keytool" -importkeystore -srckeystore "$KS" -srcstoretype JKS \
  -srcstorepass "$PASS" -srcalias "$ALIAS" -srckeypass "$PASS" \
  -destkeystore .cache/sign.p12 -deststoretype PKCS12 -deststorepass "$PASS" \
  -destkeypass "$PASS" -noprompt > /dev/null 2>&1
openssl pkcs12 -in .cache/sign.p12 -passin pass:"$PASS" -nodes -nocerts 2>/dev/null \
  | openssl pkcs8 -topk8 -nocrypt -out .cache/key.pem 2>/dev/null

openssl dgst -sha1 -sign .cache/key.pem -out .cache/jar.sig "$OUT/NokiaBrowser.jar"
JAR_SIG_B64=$(base64 -w 0 < .cache/jar.sig)
SIZE=$(wc -c < "$OUT/NokiaBrowser.jar" | tr -d ' ')

# ---------- 6. 生成签名版 JAD ----------
cat > "$OUT/client.jad" <<EOF
MIDlet-1: NokiaBrowser, , nokia.browser.NokiaBrowser
MIDlet-Name: NokiaBrowser
MIDlet-Version: 1.6.0
MIDlet-Vendor: nokrelay
MIDlet-Description: 诺基亚蓝牙浏览器 - 通过安卓手机中继上网
MIDlet-Jar-URL: NokiaBrowser.jar
MIDlet-Jar-Size: $SIZE
MicroEdition-Configuration: CLDC-1.1
MicroEdition-Profile: MIDP-2.0
MIDlet-Permissions: javax.microedition.io.Connector.bluetooth.client
MIDlet-Permissions-Opt: javax.microedition.io.Connector.bluetooth.client, javax.microedition.io.Connector.comm, javax.microedition.io.Connector.file.read, javax.microedition.io.Connector.file.write
MIDlet-Certificate-1-1: $CERT_B64
MIDlet-Jar-RSA-SHA1: $JAR_SIG_B64
Nokia-MIDlet-Category: Browser
Nokia-MIDlet-Original-Display-Size: 240x320
Nokia-MIDlet-Background-Exit: no
EOF

# ---------- 7. 校验 ----------
echo "==> 校验签名"
"$J8/jarsigner" -verify "$OUT/NokiaBrowser.jar" | head -2

echo ""
echo "完成 (签名版):"
ls -l "$OUT"
echo "证书指纹:"
"$J8/keytool" -list -v -keystore "$KS" -storepass "$PASS" -alias "$ALIAS" 2>/dev/null \
  | grep -E "SHA1:|Owner:" | sed 's/^/  /'
