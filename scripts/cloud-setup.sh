#!/usr/bin/env bash
# Claude Code のクラウド環境で TaskTimer をビルドできるようにする。
#
# やること：
#   1. Android SDK（コマンドラインツール・platform-tools・platform 36・build-tools）を入れる
#   2. ~/.gradle/init.d に設定を書き、Maven Central を Google 公式ミラーへ向ける
#      （クラウドの共有 IP は Maven Central 本家に 429 で断られるため）
#
# リポジトリ内のファイルは一切書き換えない。Mac のビルドには影響しない。
# 何度実行してもよい。済んでいるところは飛ばす。
#
# 使い方：
#   セッションの中で           bash scripts/cloud-setup.sh
#   環境のセットアップ欄から   bash <リポジトリ>/scripts/cloud-setup.sh --environment-setup
#
# 注意：実行すると Android SDK のライセンス（android-sdk-license）に同意したことになる。
set -euo pipefail

# Mac で誤って実行しても何も起きないようにする。
# 環境のセットアップ時は CLAUDE_CODE_REMOTE が無いことがあるので、引数でも許可する。
if [ "${CLAUDE_CODE_REMOTE:-}" != "true" ] && [ "${1:-}" != "--environment-setup" ]; then
  echo "cloud-setup: クラウド環境ではないので何もしません。"
  exit 0
fi
if [ "$(uname -s)" != "Linux" ]; then
  echo "cloud-setup: Linux 以外では何もしません。"
  exit 0
fi

SDK="${ANDROID_HOME:-/opt/android-sdk}"
# 版と SHA-1 は https://dl.google.com/android/repository/repository2-3.xml の値。
TOOLS_VERSION="20.0"
TOOLS_ZIP="commandlinetools-linux-14742923_latest.zip"
TOOLS_SHA1="48833c34b761c10cb20bcd16582129395d121b27"
# build-tools は AGP 9.0.1 の既定版。compileSdk や AGP を上げたらここも見直す。
PLATFORM="android-36"
BUILD_TOOLS="36.0.0"

SDKMANAGER="$SDK/cmdline-tools/$TOOLS_VERSION/bin/sdkmanager"

if [ ! -x "$SDKMANAGER" ]; then
  echo "cloud-setup: コマンドラインツールを入れます"
  mkdir -p "$SDK/cmdline-tools"
  # 途中で切れた残骸を「導入済み」と誤認しないよう、SDK 内の仮フォルダで展開してから移す。
  tmp="$(mktemp -d "$SDK/.setup.XXXXXX")"
  trap 'rm -rf "$tmp"' EXIT
  curl -fsSL --retry 3 --max-time 180 -o "$tmp/tools.zip" \
    "https://dl.google.com/android/repository/$TOOLS_ZIP"
  echo "$TOOLS_SHA1  $tmp/tools.zip" | sha1sum -c --quiet -
  unzip -q "$tmp/tools.zip" -d "$tmp"
  rm -rf "${SDK:?}/cmdline-tools/$TOOLS_VERSION"
  mv "$tmp/cmdline-tools" "$SDK/cmdline-tools/$TOOLS_VERSION"
fi

if [ ! -x "$SDK/platform-tools/adb" ] ||
   [ ! -f "$SDK/platforms/$PLATFORM/android.jar" ] ||
   [ ! -x "$SDK/build-tools/$BUILD_TOOLS/aapt2" ]; then
  echo "cloud-setup: SDK パッケージを入れます"
  # 必要なパッケージのライセンスだけに答える（--licenses での一括同意はしない）。
  # yes は sdkmanager が先に終わると SIGPIPE で落ちるので、pipefail に拾わせない。
  { yes 2>/dev/null || true; } | "$SDKMANAGER" --sdk_root="$SDK" \
    "platform-tools" "platforms;$PLATFORM" "build-tools;$BUILD_TOOLS" >"$SDK/.setup.log" 2>&1 || {
      tail -n 40 "$SDK/.setup.log" >&2
      exit 1
    }
fi

INIT_DIR="${GRADLE_USER_HOME:-$HOME/.gradle}/init.d"
mkdir -p "$INIT_DIR"
cat >"$INIT_DIR/tasktimer-cloud.init.gradle" <<GRADLE
// scripts/cloud-setup.sh が生成。直接編集しない。
// セットアップスクリプトからは環境変数を後のセッションへ渡せないので、SDK の場所はここで伝える。
if (!System.getenv('ANDROID_HOME')) {
    System.setProperty('android.home', '$SDK')
}

def useMirror = { repo ->
    if (repo instanceof MavenArtifactRepository && repo.url?.host in ['repo.maven.apache.org', 'repo1.maven.org']) {
        repo.url = 'https://maven-central.storage-download.googleapis.com/maven2/'
    }
}
settingsEvaluated { settings ->
    settings.pluginManagement.repositories.all(useMirror)
    settings.dependencyResolutionManagement.repositories.all(useMirror)
}
GRADLE

echo "cloud-setup: 完了（SDK: $SDK）"
