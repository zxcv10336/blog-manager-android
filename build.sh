#!/usr/bin/env bash
# 一键打包：环境缺失自己装，密钥缺失自己生成，版本号自动递增，最后输出带版本号的 APK。
# 签名口令不写死在脚本里，优先取环境变量 BLOGADMIN_KEYSTORE_PASSWORD，其次 local.properties。
# 用法：
#   ./build.sh              # 用当前版本号打包
#   ./build.sh 1.2.0        # 升到 1.2.0（versionCode 自动 +1）再打包
set -euo pipefail

PROJ="$(cd "$(dirname "$0")" && pwd)"
OUT_DIR="$(dirname "$PROJ")"
VERSION="${1:-}"
LOCAL_PROPS="$PROJ/local.properties"

log() { printf '\033[36m[build]\033[0m %s\n' "$*"; }
die() { printf '\033[31m[build] %s\033[0m\n' "$*" >&2; exit 1; }

prop() { [ -f "$LOCAL_PROPS" ] && grep -E "^$1=" "$LOCAL_PROPS" | tail -1 | cut -d= -f2- || true; }
set_prop() {
  local k="$1" v="$2"
  touch "$LOCAL_PROPS"
  grep -v -E "^$k=" "$LOCAL_PROPS" > "$LOCAL_PROPS.tmp" || true
  mv "$LOCAL_PROPS.tmp" "$LOCAL_PROPS"
  printf '%s=%s\n' "$k" "$v" >> "$LOCAL_PROPS"
}

# 1. JDK 17 ---------------------------------------------------------------
if [ -z "${JAVA_HOME:-}" ] || [ ! -x "${JAVA_HOME}/bin/javac" ]; then
  if [ -d /usr/lib/jvm/java-17-openjdk-amd64 ]; then
    export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
  else
    log "安装 OpenJDK 17"
    sudo apt-get update -qq && sudo apt-get install -y -qq openjdk-17-jdk-headless unzip curl
    export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
  fi
fi
export PATH="$JAVA_HOME/bin:$PATH"

# 2. Android SDK ----------------------------------------------------------
export ANDROID_HOME="${ANDROID_HOME:-$HOME/android-sdk}"
SDKMANAGER="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
if [ ! -x "$SDKMANAGER" ]; then
  log "安装 Android commandline-tools 到 $ANDROID_HOME"
  mkdir -p "$ANDROID_HOME/cmdline-tools"
  TMP=$(mktemp -d)
  curl -fsSL -o "$TMP/tools.zip" https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
  unzip -q "$TMP/tools.zip" -d "$TMP"
  mv "$TMP/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
  rm -rf "$TMP"
fi
# 代理变量为空串会让 sdkmanager 报 "proxy server URL ... could not be parsed"
unset HTTP_PROXY HTTPS_PROXY http_proxy https_proxy ALL_PROXY all_proxy || true

if [ ! -d "$ANDROID_HOME/platforms/android-34" ] || [ ! -d "$ANDROID_HOME/build-tools/34.0.0" ]; then
  log "安装 platform 34 / build-tools 34"
  yes | "$SDKMANAGER" --licenses >/dev/null 2>&1 || true
  "$SDKMANAGER" "platform-tools" "platforms;android-34" "build-tools;34.0.0" >/dev/null
fi
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/build-tools/34.0.0:$PATH"

# local.properties 只补 sdk.dir，不覆盖已有的签名配置
if ! grep -q '^sdk.dir=' "$LOCAL_PROPS" 2>/dev/null; then
  set_prop sdk.dir "$ANDROID_HOME"
fi

# 3. Gradle ---------------------------------------------------------------
GRADLE="$HOME/gradle/gradle-8.7/bin/gradle"
if [ ! -x "$GRADLE" ]; then
  log "安装 Gradle 8.7"
  TMP=$(mktemp -d)
  curl -fsSL -o "$TMP/g.zip" https://services.gradle.org/distributions/gradle-8.7-bin.zip
  unzip -q "$TMP/g.zip" -d "$HOME/gradle"
  rm -rf "$TMP"
fi

# 4. 签名密钥（密钥库与口令都不进仓库） -----------------------------------
KS="$(prop blogadmin.keystore.path)"
[ -n "$KS" ] || KS="../keystore/blogadmin.jks"
case "$KS" in
  /*) KS_ABS="$KS" ;;
  *)  # Gradle 里 file("../keystore/x.jks") 是相对 app 模块解析的
      if [ -f "$PROJ/app/$KS" ]; then KS_ABS="$PROJ/app/$KS"; else KS_ABS="$PROJ/app/$KS"; fi ;;
esac
PASS="${BLOGADMIN_KEYSTORE_PASSWORD:-$(prop blogadmin.keystore.password)}"

if [ ! -f "$KS_ABS" ]; then
  log "生成签名密钥"
  [ -n "$PASS" ] || PASS="$(LC_ALL=C tr -dc 'A-Za-z0-9' </dev/urandom | head -c 24)"
  mkdir -p "$(dirname "$KS_ABS")"
  keytool -genkeypair -v -keystore "$KS_ABS" -storepass "$PASS" -keypass "$PASS" \
    -alias blogadmin -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Blog Manager, OU=Android, O=BlogManager, C=CN" >/dev/null
  set_prop blogadmin.keystore.password "$PASS"
  set_prop blogadmin.keystore.path "$KS"
  set_prop blogadmin.key.alias "blogadmin"
fi

if [ -z "$PASS" ]; then
  die "缺少签名口令：请设置环境变量 BLOGADMIN_KEYSTORE_PASSWORD，或在 local.properties 写入 blogadmin.keystore.password"
fi
export BLOGADMIN_KEYSTORE_PASSWORD="$PASS"

# 5. 版本号 ---------------------------------------------------------------
GRADLE_FILE="$PROJ/app/build.gradle"
CODE=$(grep -oP 'versionCode\s+\K[0-9]+' "$GRADLE_FILE" | head -1)
NAME=$(grep -oP 'versionName\s+"\K[^"]+' "$GRADLE_FILE" | head -1)
if [ -n "$VERSION" ]; then
  [ "$VERSION" = "$NAME" ] && die "版本号没变：$NAME"
  CODE=$((CODE + 1))
  sed -i "s/versionCode .*/versionCode $CODE/" "$GRADLE_FILE"
  sed -i "s/versionName \".*\"/versionName \"$VERSION\"/" "$GRADLE_FILE"
  NAME="$VERSION"
  log "版本升到 $NAME（versionCode $CODE）"
else
  log "使用现有版本 $NAME（versionCode $CODE）"
fi

# 6. 打包 -----------------------------------------------------------------
log "开始编译（自用 + 开源两个渠道）"
"$GRADLE" -p "$PROJ" assemblePersonalRelease assembleOssRelease --no-daemon -q

APK_P="$PROJ/app/build/outputs/apk/personal/release/app-personal-release.apk"
APK_O="$PROJ/app/build/outputs/apk/oss/release/app-oss-release.apk"
[ -f "$APK_P" ] || die "没找到自用产物 $APK_P"
[ -f "$APK_O" ] || die "没找到开源产物 $APK_O"

# 7. 校验并输出 -----------------------------------------------------------
"$ANDROID_HOME/build-tools/34.0.0/apksigner" verify "$APK_P" || die "自用包签名校验失败"
"$ANDROID_HOME/build-tools/34.0.0/apksigner" verify "$APK_O" || die "开源包签名校验失败"
TARGET_P="$OUT_DIR/博客管理器_自用_v${NAME}.apk"
TARGET_O="$OUT_DIR/博客管理器_开源_v${NAME}.apk"
cp -f "$APK_P" "$TARGET_P"
cp -f "$APK_O" "$TARGET_O"
log "自用：$TARGET_P（$(du -h "$TARGET_P" | cut -f1)）"
log "开源：$TARGET_O（$(du -h "$TARGET_O" | cut -f1)）"
