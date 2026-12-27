# クラウドでのビルド確認の報告（2026-12-27）

**結果：クラウドの作業環境で、テストとビルドの両方が通った。** 対象は `origin/master` の `63ca87a`。

| 項目 | 結果 |
|---|---|
| テスト | 157件実行、失敗 0、スキップ 0 |
| かかった時間 | 準備 約7秒、テストとビルド 3分4秒（部品を何も持っていない初回） |
| APK | `app/build/outputs/apk/debug/app-debug.apk`、51,190,015 バイト（約 48.8 MiB） |

## 使い方

```bash
bash scripts/cloud-setup.sh
```

```bash
bash ./gradlew testDebugUnitTest assembleDebug --console=plain
```

`scripts/cloud-setup.sh` は Mac では何もしない。2回続けて実行し、2回目は設定が変わらず約0.01秒で終わることを確かめた。

## Gradle の出力の最後

`Picked up ...` で始まる Java の設定表示だけ省いた。

```
> Task :app:testDebugUnitTest
> Task :app:createDebugApkListingFileRedirect
> Task :app:assembleDebug

BUILD SUCCESSFUL in 3m 4s
46 actionable tasks: 46 executed
Consider enabling configuration cache to speed up this build: https://docs.gradle.org/9.1.0/userguide/configuration_cache_enabling.html
```

## 準備のスクリプトがすること

- Google のコマンドラインツール 20.0 を取得し、公開されている SHA-1 と照合してから入れる。
- `platform-tools`、`platforms;android-36`、`build-tools;36.0.0` を入れる。
- 同意するのは `android-sdk-license` だけ。ほかの規約が必要になったり、規約の本文が変わったりしたら、同意せずに止まる。
- Maven Central（クラウドからは 429 で断られる）の代わりに、Google の公式ミラーを使う。設定は `~/.gradle/init.d` に置き、リポジトリの Gradle ファイルは変えない。
- SDK の場所を `local.properties`（git の管理外）に書く。

## Aki が変える必要があるもの

ビルドを通すために必須のものは無い。クラウド環境の設定も、見ても変えてもいない。

任意のもの：

1. **`gradlew` に実行の許可が付いていない。** `./gradlew` と打つと `Permission denied` になるので、今回は `bash ./gradlew` で動かした。`./gradlew` のまま使いたければ、`git update-index --chmod=+x gradlew` を実行してコミットする。
2. **`CLAUDE.md` の「クラウドの環境は Maven Central に 429 で断られビルドできない」は、このスクリプトを使えば当てはまらない。** 今回は書き換えていない。

## 気をつけること

- **この APK は、いまの Pixel のアプリに上書きできない見込み。** 署名の鍵はこの環境で新しく作られたもので、Mac の鍵とは別になる。上書きできないからとアプリを消すと、端末の中の記録も消える。Pixel に入れる APK は、これまでどおり Mac で作る。
- **この APK には褒美パックのカード画像が入っていない。** git の管理外のため。テストとビルドには影響しなかったが、アプリの褒美パックではカードの画像が出ない見込み。
- 確かめたのはテストとビルドだけ。アプリの起動や、画面・通知・覆い・振動の動きは確かめていない。
- 作業環境は使い終わると消えるため、新しい環境では準備のスクリプトをもう一度実行する。
