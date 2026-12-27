#!/usr/bin/env bash
# 发公开渠道：升版本 → 编译 → 查包里有没有后端痕迹 → 提交 → 发 GitHub Release。
# 只发去后端包到 zxcv10336/blog-manager-android，资产名固定 BlogManager-latest.apk
# （官网「下载客户端」按钮就是这个固定地址，改名会让线上按钮 404）。
#
# 用法：./release.sh 2.1.4
# 自用带后端包另走一遍：填好 local.properties 的 blogadmin.comments.* 后
#   ./build.sh 2.1.4  （versionCode 会再 +1，属正常）
#   再把产物发到 zxcv10336/blog-manager-selfuse，资产名 BlogManager-with-backend.apk
set -euo pipefail

PROJ="$(cd "$(dirname "$0")" && pwd)"
cd "$PROJ"
VERSION="${1:-}"
[ -n "$VERSION" ] || { echo "用法：./release.sh <版本号>，例如 ./release.sh 2.1.4" >&2; exit 1; }

die() { printf '\033[31m[release] %s\033[0m\n' "$*" >&2; exit 1; }
log() { printf '\033[36m[release]\033[0m %s\n' "$*"; }

# 1. 公开包不许带后端：local.properties 里后端相关项必须为空 ---------------
if [ -f local.properties ]; then
  for k in blogadmin.comments.api blogadmin.comments.api2 blogadmin.comments.token blogadmin.supabase.anon; do
    v=$(grep -E "^${k}=" local.properties | tail -1 | cut -d= -f2- || true)
    [ -z "${v:-}" ] || die "$k 不为空：公开包不能带后端。先清空再发，或改用自用渠道"
  done
fi

# 2. 编译 ---------------------------------------------------------------
./build.sh "$VERSION"
NAME=$(grep -oP 'versionName\s+"\K[^"]+' app/build.gradle | head -1)
APK="$(dirname "$PROJ")/博客管理器_v${NAME}.apk"
[ -f "$APK" ] || die "没找到产物 $APK"

# 3. 兜底扫描：dex 与 assets 里不能出现真实后端域名/项目标识 --------------
TMP=$(mktemp -d)
unzip -o -q "$APK" -d "$TMP"
LEAK=$(grep -raoE '[a-z0-9]{20}\.supabase\.co|https://[a-z0-9-]+-[0-9]{9,}\.ap-[a-z0-9-]+\.app\.tcloudbase\.com' "$TMP" | head -3 || true)
if [ -n "$LEAK" ]; then
  rm -rf "$TMP"
  die "包里发现后端标识，已中止发布：$LEAK"
fi
rm -rf "$TMP"
log "已确认包内没有后端域名与项目标识"

# 4. 提交版本号 ---------------------------------------------------------
git add -A app/build.gradle
if ! git diff --cached --quiet; then
  git -c user.name=zxcv10336 -c user.email=zxcv10336@users.noreply.github.com \
    commit -q -m "v${NAME}"
  git push -q origin HEAD:main || die "推送失败"
fi

# 5. 发 Release（资产名固定）-------------------------------------------
ASSET_DIR=$(mktemp -d)
cp "$APK" "$ASSET_DIR/BlogManager-latest.apk"
SHA=$(sha256sum "$ASSET_DIR/BlogManager-latest.apk" 2>/dev/null | cut -d' ' -f1 || shasum -a 256 "$ASSET_DIR/BlogManager-latest.apk" | cut -d' ' -f1)
gh release create "v${NAME}" "$ASSET_DIR/BlogManager-latest.apk" \
  --repo zxcv10336/blog-manager-android \
  --title "博客管理器 v${NAME}" \
  --notes "去后端公开版，包内不含任何后端地址与项目标识，签名与历史版本一致，可直接覆盖安装。

SHA256：${SHA}"
rm -rf "$ASSET_DIR"

# 老 gh 会把资产名按非 ASCII 截断（曾出现 _v2.1.8.apk），官网固定直链就 404 了。
# 名字对不上就用 API 改回来，改完再验直链。
ACTUAL=$(gh api "repos/zxcv10336/blog-manager-android/releases/tags/v${NAME}" --jq '.assets[0].name' 2>/dev/null || echo "")
if [ "$ACTUAL" != "BlogManager-latest.apk" ]; then
  log "资产名是 '$ACTUAL'，改回 BlogManager-latest.apk"
  AID=$(gh api "repos/zxcv10336/blog-manager-android/releases/tags/v${NAME}" --jq '.assets[0].id')
  gh api --method PATCH "repos/zxcv10336/blog-manager-android/releases/assets/${AID}" \
    -f name="BlogManager-latest.apk" >/dev/null || die "资产改名失败"
fi
CODE=$(curl -sL -o /dev/null -w '%{http_code}' --max-time 120 \
  "https://github.com/zxcv10336/blog-manager-android/releases/latest/download/BlogManager-latest.apk" || echo 000)
[ "$CODE" = "200" ] || log "警告：官网固定直链还是 $CODE，稍后 CDN 生效，或手动复核"
log "完成：https://github.com/zxcv10336/blog-manager-android/releases/tag/v${NAME}"
log "官网固定下载地址：https://github.com/zxcv10336/blog-manager-android/releases/latest/download/BlogManager-latest.apk"
