#!/usr/bin/env bash
# 一条命令走完：升版本 → 编译自用/开源两条线 → 提交 → 发 GitHub Release（只传开源包）。
# 用法：./release.sh 1.12.0
set -euo pipefail

PROJ="$(cd "$(dirname "$0")" && pwd)"
cd "$PROJ"
VERSION="${1:-}"
[ -n "$VERSION" ] || { echo "用法：./release.sh <版本号>，例如 ./release.sh 1.12.0" >&2; exit 1; }

./build.sh "$VERSION"

NAME=$(grep -oP 'versionName\s+"\K[^"]+' app/build.gradle | head -1)
OUT_DIR="$(dirname "$PROJ")"
OSS_APK="$OUT_DIR/博客管理器_开源_v${NAME}.apk"
[ -f "$OSS_APK" ] || { echo "缺少开源包 $OSS_APK" >&2; exit 1; }

[ -n "$(git config user.email || true)" ] || { echo "先配置 git 身份：git config user.email / user.name" >&2; exit 1; }
git add app/build.gradle
git commit -m "v${NAME}" || true
git push
REPO=$(gh repo view --json nameWithOwner -q .nameWithOwner)
TMP=$(mktemp -d)
cp "$OSS_APK" "$TMP/BlogManager-v${NAME}.apk"
gh release create "v${NAME}" "$TMP/BlogManager-v${NAME}.apk" \
  --repo "$REPO" --title "博客管理器 v${NAME}" --notes "开源渠道构建，签名与自用版一致。

- 应用内检查更新可直接从本 Release 升级
- 自用包不随仓库发布"
rm -rf "$TMP"
echo "完成：$(gh release view "v${NAME}" --repo "$REPO" --json url -q .url)"
