#!/usr/bin/env bash
# クラウドの作業環境（Claude Code on the web）で、テストとビルドができるように準備する。
#   bash scripts/cloud-setup.sh
#   bash ./gradlew testDebugUnitTest assembleDebug
# Mac では何もしない。何度実行してもよい。リポジトリの Gradle ファイルには触らない。
set -euo pipefail

if [ "${CLAUDE_CODE_REMOTE:-}" != "true" ]; then
  echo "クラウドの環境ではないので何もしません。"
  exit 0
fi

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SDK="${ANDROID_HOME:-$HOME/android-sdk}"
GRADLE_HOME_DIR="${GRADLE_USER_HOME:-$HOME/.gradle}"

# 版と SHA-1 は https://dl.google.com/android/repository/repository2-3.xml に載っている値。
# 「latest」を追うと検査する値が決まらないので固定する。
TOOLS_VERSION="20.0"
TOOLS_ZIP="commandlinetools-linux-14742923_latest.zip"
TOOLS_SHA1="48833c34b761c10cb20bcd16582129395d121b27"

# build-tools は AGP 9.0.1 の既定の版。AGP を上げたらここも見直す。
PACKAGES=("platform-tools" "platforms;android-36" "build-tools;36.0.0")

# Aki が同意したのは android-sdk-license だけ（2026-12-27）。その本文のハッシュ。
# 本文が変わるとハッシュも変わり、新しい規約に勝手に同意することなくここで止まる。
LICENSE_HASH="24333f8a63b6825ea9c5514f83c2829b004d1fee"

# --- 1. コマンドラインツール ---
SDKMANAGER="$SDK/cmdline-tools/$TOOLS_VERSION/bin/sdkmanager"
if [ ! -x "$SDKMANAGER" ]; then
  echo "コマンドラインツール $TOOLS_VERSION を入れます"
  TMP="$(mktemp -d)"
  trap 'rm -rf "$TMP"' EXIT
  curl -fsSL --retry 4 -o "$TMP/tools.zip" "https://dl.google.com/android/repository/$TOOLS_ZIP"
  echo "$TOOLS_SHA1  $TMP/tools.zip" | sha1sum -c --quiet -
  unzip -q "$TMP/tools.zip" -d "$TMP"
  mkdir -p "$SDK/cmdline-tools"
  # 途中で止まった前回の残りがあっても入れ直せるように、先に消す。
  rm -rf "${SDK:?}/cmdline-tools/$TOOLS_VERSION"
  mv "$TMP/cmdline-tools" "$SDK/cmdline-tools/$TOOLS_VERSION"
fi

# --- 2. 規約への同意（android-sdk-license だけ） ---
# `yes | sdkmanager --licenses` は全部の規約に同意してしまうので使わない。
mkdir -p "$SDK/licenses"
printf '\n%s\n' "$LICENSE_HASH" > "$SDK/licenses/android-sdk-license"

# --- 3. SDK の部品 ---
MISSING=()
for p in "${PACKAGES[@]}"; do
  [ -f "$SDK/${p//;//}/package.xml" ] || MISSING+=("$p")
done
if [ "${#MISSING[@]}" -gt 0 ]; then
  echo "SDK の部品を入れます: ${MISSING[*]}"
  # 入力を閉じておき、ほかの規約を聞かれたら同意せずに止まるようにする。
  "$SDKMANAGER" --sdk_root="$SDK" "${MISSING[@]}" < /dev/null
  # 規約に同意していない部品は飛ばされるだけで成功扱いになることがあるので、入ったか確かめる。
  for p in "${MISSING[@]}"; do
    if [ ! -f "$SDK/${p//;//}/package.xml" ]; then
      echo "入りませんでした: $p" >&2
      exit 1
    fi
  done
fi

# --- 4. Maven Central の代わりに Google の公式ミラーを使う ---
# クラウドからの Maven Central は 429 で断られる。settings.gradle.kts は変えたくないので、
# 読み込まれたリポジトリの行き先だけを差し替える。
mkdir -p "$GRADLE_HOME_DIR/init.d"
cat > "$GRADLE_HOME_DIR/init.d/maven-central-mirror.gradle" <<'GRADLE'
// scripts/cloud-setup.sh が作ったファイル。直接直さず、元のスクリプトを直すこと。
def mirror = uri('https://maven-central.storage-download.googleapis.com/maven2/')
def centralHosts = ['repo.maven.apache.org', 'repo1.maven.org']

def useMirror = { repos ->
    repos.withType(MavenArtifactRepository).configureEach { repo ->
        if (repo.url?.host in centralHosts) {
            repo.url = mirror
        }
    }
}

beforeSettings { settings ->
    useMirror(settings.buildscript.repositories)
    useMirror(settings.pluginManagement.repositories)
    useMirror(settings.dependencyResolutionManagement.repositories)
}
GRADLE

# --- 5. SDK の場所（local.properties は git の管理外） ---
PROPS="$ROOT/local.properties"
touch "$PROPS"
if ! grep -qxF "sdk.dir=$SDK" "$PROPS"; then
  sed -i '/^sdk\.dir=/d' "$PROPS"
  # 末尾に改行の無いファイルでも、前の行とつながらないようにする。
  [ -z "$(tail -c1 "$PROPS")" ] || echo >> "$PROPS"
  echo "sdk.dir=$SDK" >> "$PROPS"
fi

echo "準備ができました（SDK: $SDK）"
