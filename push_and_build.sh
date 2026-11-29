#!/usr/bin/env bash
# QuantMusic 首次推送到 GitHub 并触发 Actions 出包
# 用法：在本地机器（已登录 gh）执行  bash push_and_build.sh
set -euo pipefail

cd "$(dirname "$0")"

REPO="https://github.com/kitten-UX/QMusic.git"
BRANCH="main"

echo "==> 1/6 校验必要文件"
for f in gradle/wrapper/gradle-wrapper.jar gradle/wrapper/gradle-wrapper.properties \
         gradlew keystore/quantmusic.jks .github/workflows/android-build.yml; do
  [ -f "$f" ] || { echo "缺少文件: $f"; exit 1; }
  echo "   ok  $f"
done

echo "==> 2/6 初始化仓库"
if [ ! -d .git ]; then
  git init -b "$BRANCH"
else
  echo "   已存在 .git，跳过 init"
fi

echo "==> 3/6 确认 .gitignore 没有误伤关键文件"
for f in gradle/wrapper/gradle-wrapper.jar keystore/quantmusic.jks; do
  if git check-ignore -q "$f" 2>/dev/null; then
    echo "   !! $f 被 .gitignore 忽略，请先修正 .gitignore"; exit 1
  fi
  echo "   不会被忽略  $f"
done

echo "==> 3.5 检查 workflow 的 packages 是否为单行（多行会被 setup-android 当成一个包名）"
if grep -q "packages: |" .github/workflows/android-build.yml 2>/dev/null; then
  echo "   !! .github/workflows/android-build.yml 的 packages 用了 YAML 多行块，"
  echo "      setup-android 会把整段当成一个包名，导致 Failed to find package。"
  echo "      请改为单行：packages: 'platforms;android-35 build-tools;35.0.0'"
  exit 1
fi
echo "   ok  packages 为单行写法"

echo "==> 4/6 提交"
git add -A
git commit -m "feat: QuantMusic 0.15beta" || echo "   没有新改动可提交"

echo "==> 5/6 设置远端并推送"
git remote remove origin 2>/dev/null || true
git remote add origin "$REPO"
git branch -M "$BRANCH"
git push -u origin "$BRANCH"

echo "==> 6/6 触发构建"
gh workflow run android-build.yml --ref "$BRANCH" || echo "   (push 已可能自动触发，跳过手动触发)"
sleep 8
gh run list --workflow=android-build.yml --limit 3

cat <<'EOF'

下一步：
  gh run watch                                    # 实时看构建
  gh run download <run-id> --name QuantMusic-apk  # 下载 APK
EOF
