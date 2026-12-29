# CLAUDE.md — Claude Code への指示書

## 知識の置き場所

この PJ の知識（決まっていること・いまの状態・次の一手・用語集・決定記録・タスク）は `~/dev/knowledge-base/PJ_task-timer-app/` にある。作業の前にマスターページ `~/dev/knowledge-base/PJ_task-timer-app/02_facts/PJ_task-timer-app.md` を読む。画面・動き・守り方を変える前に、同じフォルダの `方針.md` も読む。

## このプロジェクトについて

Pixel 9a 用のネイティブ Android アプリ「TaskTimer」。Aki が毎日使っている完成したアプリで、いまは機能を足す段階。
タスクの時間計測ツール。予定時間を超えたら全画面で強制的に「延長か終了か」を選ばせる。

## 最初にやること

1. 上のマスターページを読む（いまの状態と次の一手）
2. 足す機能の文書を読む（例：`docs/07_REWARD_PACK.md`）。**新しい機能の仕様は機能ごとの文書が正本**
3. `docs/05_ANDROID_CONSTRAINTS.md` — 権限と OS 制約。ここを読まずに書くと必ず壊れる

> `docs/01〜06` は最初の設計。Notion 同期・音楽連携・決済と小銭・タスクタブなど、その後に足したものは書かれていない。「これから作るもの」ではなく「最初の設計」として読む。

## ユーザーについて

- 名前：Aki
- Android 固有の概念（Gradle、AGP、KSP、フォアグラウンドサービスなど）は Web の言葉に置き換えて説明する（下の対訳表）
- **日本語で応答する**

### 計画・提案の書き方（2026-09-07 に Aki から明示的に依頼）

計画（プランモードのファイル、機能の提案、仕様のすり合わせ）は
**エンジニアではない人がそのまま読める文章**で書く。

- 書く：ユーザーが画面で何をするか、そのとき何が起きるか、「操作 → 起きること」の表、使用感、手順、限界
- 書かない：関数名、ファイル名、クラス名、ライブラリの説明、「○○を使います」という技術選定の羅列
- 理由：Aki は「この関数を使います」と言われても正しいか判断できない。
  「こう動く」と書かれていれば「そこは違う／こうしてほしい」と指示が出せる
- 技術的な設計メモが必要なら会話の中（自分用）に留め、プランファイルには入れない

---

## 進め方の原則

### 1. 機能ごとに進め、Pixel への導入は Aki の合図を待つ

画面や操作を新しく作る・変えるときは、いきなり実装しない。先に触れる見本を出し、Aki が操作感を確かめて「これでいい」と言ってから実装する。
「修正して」と頼まれたときも同じ。例外は画面も操作も変わらない修正と、文言・余白だけの小さな修正。
見本の作り方は `~/dev/knowledge-base/skills/tap-mockup/SKILL.md` に従う。

機能ごとにブランチを切り、テストとビルドが通ったら Aki に報告して実機確認を頼む。
Pixel へのインストール・D1・Worker への本番投入は、Aki が合図するまでしない。

### 2. 実機確認を挟む

Android は「コードは正しいのに実機で動かない」が日常的に起きる。
特に権限・通知・アラーム・オーバーレイは**必ず実機で確認**する。
エミュレータでは full-screen intent とオーバーレイの挙動が実機と異なる。

Aki が実機確認をやりやすいように、**確認手順を具体的に書いて渡す**こと。
「動作確認してください」ではなく、
「① タイマーを 1 分で開始 ② 画面を消す ③ 1 分待つ ④ 画面が点いて超過画面が出るか」と書く。

### 3. ビルドエラーの直し方

Gradle まわりは初見だと迷宮なので、以下を守る。

- ❌ **バージョンを闇雲に上げ下げしない**
- ✅ エラーメッセージが指している依存関係・タスク名を特定してから直す
- ✅ 同じエラーで 2 回失敗したら、**推測で直し続けずに Aki に状況を説明する**
- ✅ バージョンは `gradle/libs.versions.toml` に集約。`build.gradle.kts` に直書きしない

### 4. 質問すべきとき

以下は勝手に決めず、必ず聞く。

- `docs/01_SPEC.md` に書かれていない仕様の判断
- 新しいライブラリの追加（`docs/02_ARCHITECTURE.md` の選定を変える）
- スコープ外（`docs/01_SPEC.md` 7 章）のことをやりたくなったとき

### 5. コミット

意味のある単位でコミットする。コミットメッセージは日本語で、何を実現したかを書く（例：`ホームに稼ぐ日を決めるシートを追加`）。

---

## コーディング規約

### 全般

- Kotlin。Java は書かない
- UI は Jetpack Compose のみ。XML レイアウトは書かない
  （ただしオーバーレイの `WindowManager` 用ビューは Compose を `ComposeView` で載せる）
- **DI は手動**（`AppContainer`）。**Hilt を導入しない**
- コメントは日本語。ただし「何をしているか」ではなく「**なぜそうしたか**」を書く

### 命名

- Composable は名詞（`HomeScreen`, `TagChip`）
- ViewModel の公開状態は `uiState: StateFlow<XxxUiState>` の 1 本にまとめる
- Entity は `XxxEntity`、ドメインモデルは `Xxx`。**両者を混ぜない**

### 状態管理（重要）

- **進行中セッションの唯一の正は Room の `status = RUNNING` レコード**
- サービス・ViewModel・オーバーレイがそれぞれ状態を持たない。全員が
  `SessionRepository.observeRunningSession()` を購読する
- **経過時間はカウンタで積算しない。** 必ず `now - session.startedAt` で計算する
- **期限判定は `AlarmManager` だけが行う。** サービスのティックは表示更新専用

### 純関数とテスト

`domain/` 配下は副作用ゼロの純関数にし、**ユニットテストを必ず書く**。
特に `DailyAggregator.splitByDay()`（日またぎの按分）は境界ケースを厚くテストする。

### ビルドとテスト

ビルドとテストは Aki の Mac でもクラウドでもできる。

- クラウドでは、先に `bash scripts/cloud-setup.sh` を実行する（Android SDK を入れ、429 を返す Maven Central を Google 公式ミラーに向ける。何度実行してもよい）
- クラウドで `./gradlew` が Permission denied になるときは `sh ./gradlew …` で実行する
- 実機に入れる APK は Mac で作る（クラウドは署名鍵が違うので上書きできず、Git 管理外のパック画像も入らない）

- ロジックの検証：`./gradlew testDebugUnitTest`
- ビルド：`./gradlew assembleDebug`
- 動作の確認：画面・時間切れ・覆い・振動・非常口に関わる変更は、見せる前に `.claude/skills/verify/SKILL.md` に従って仮想 Pixel で通す

---

## 絶対にやってはいけないこと

| ❌ | 理由 |
|---|---|
| `TimerService` のカウンタで期限を判定する | Doze で止まると鳴らない |
| `AlarmManager.setExact()` を使う | Doze 中に発火しない。`setExactAndAllowWhileIdle()` を使う |
| `foregroundServiceType="shortService"` | 3 分で強制終了される。`specialUse` を使う |
| `SCHEDULE_EXACT_ALARM` を宣言する | `USE_EXACT_ALARM` を使う。両方宣言もダメ |
| オーバーレイに非常口を実装しない | **バグると端末が操作不能になる。事故る** |
| 権限がある前提でクラッシュさせる | 権限は剥奪されうる。確認してデグレード動作する |
| Hilt を入れる | KSP との組み合わせでビルドが不安定。手動 DI で足りる |
| スコープ外の機能を作る | `docs/01_SPEC.md` 7 章を参照 |
| `sync/` 以外から Notion API を叩く | Notion への送信は `sync/` の送信待ち行列経由だけ。画面や Repository から直接叩かない |
| ホームに「中断（記録して停止）」を戻す | 記録が止まる瞬間を作らない。終えるときは必ず次を始める |
| ライトテーマを作る | ダークモードのみ |

---

## オーバーレイを触るときの安全手順

オーバーレイは端末が操作不能になるリスクがある。**必ずこの順で作る。**

1. まず**非常口**（画面右上 30 秒長押し → 強制終了）を実装する
2. 非常口が動くことを、ブロック機能を有効にする前にテストする
3. `adb shell am force-stop com.aki.tasktimer` で強制終了できることを Aki に確認してもらう
4. そのうえでブロック機能を有効にする

オーバーレイの起動は必ず `try/catch` で囲み、失敗しても通常動作を続ける。

---

## 用語の対訳（Aki への説明用）

Android 未経験者に説明するとき、以下の対応を意識すると通じやすい。

| Android | Web で言うと |
|---|---|
| Activity | ページ（画面全体） |
| Composable | React のコンポーネント |
| ViewModel | 状態管理層（Redux store / Zustand に近い） |
| Room | ORM（Prisma、TypeORM に近い） |
| DataStore | localStorage の型安全版 |
| Foreground Service | Service Worker の常駐版（ただし OS に殺されにくい） |
| AlarmManager | cron。OS が時刻になったら起こしてくれる |
| Gradle | npm + webpack を足したもの |
| `libs.versions.toml` | package.json の dependencies |
| AGP | ビルドツールチェーン本体 |
