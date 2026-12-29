# 07 褒美パック（予定どおり終えたらパックを1つもらう）

状態: **確定**（2026-12-16 Aki が返事）。

## 1. 何が起きるか（Aki 向け）

| 操作 | 起きること |
|---|---|
| タスクを計っていて、予定時間になる前に「タスクを終了する」を押す | 同じ弾のパックが3つ届く（弾は無作為に1つ選ぶ。未開封に3つ足される） |
| 予定時間を過ぎて超過画面が出た（延長した・非常口で閉じたも含む） | その回はパックなし |
| ホームの右下のパックのボタンを押す | パックの画面が開く。未開封の山から1つずつ開けられる |
| パックの画面で開ける | 見本と同じ。1枚ずつめくり、図鑑に登録する |

- 「超過」＝当初の予定時間（延長を足す前の見積もり）に達したこと。期限ちょうども超過とみなす（既存の超過判定と同じ）。
- 判定の時刻は「タスクを終了する」を押した瞬間。評価や次のタスク選びで予定時間を過ぎても、押した時点で間に合っていればもらえる。
- 対象は計測1回ごと。完了スイッチの ON/OFF は問わない。
- 弾は #100 より前から無作為（見本のまま）。中身の比率も見本のまま。
- 100の9弾を追加。開封は旧版と同じ横切りで、NEWで「次へ」の上の「☆ 気になる」を押す。図鑑でも星を付け外しできる。
- 星を付け外ししたカード番号だけを、同じWi-FiかPixelのテザリングに接続したMacで起動中の対戦アプリへ自動で送る。つながらない場合は「同期待ち」で保存し、自動で再試行する。Macで外した星は次にパック画面を開いて同期したときに反映する。個人用の設定は対戦側の docs/hundred.md を参照。
- 図鑑・ポイント・未開封の数は Pixel の中だけに残す。D1 や Notion には送らない。

## 2. 見本からアプリへの持ち込み方

- 見本 `knowledge-base/PJ_task-timer-app/06_large/褒美パック見本/`（git 外）を、アプリの WebView でそのまま動かす。硬貨の山（`app/src/main/assets/coinpile/`）と同じやり方。
- カード画像（約75MB、公式の画像）は GitHub に上げない。`app/src/main/assets/pack/` は `.gitignore` に入れ、Mac のビルドの前に見本の場所からコピーする手順（スクリプト）を用意する。そのため、ビルドは Aki の Mac でしかできない。
- 見本の `seed()`（見せるための初期データ）と「パックを足す」ボタンは消す。未開封の数・図鑑はアプリ側から渡し、変わったらアプリ側へ返す。

## 3. 実装の範囲（opencode 向け）

触ってよい:
- `app/src/main/java/com/aki/tasktimer/domain/RewardPackRules.kt`（新規。純関数）
- `app/src/test/java/com/aki/tasktimer/domain/RewardPackRulesTest.kt`（新規）
- `app/src/main/java/com/aki/tasktimer/data/reward/`（新規。未開封数・図鑑の保存。DataStore か SharedPreferences。Room は使わない＝DB の version を上げない）
- `app/src/main/java/com/aki/tasktimer/ui/reward/`（新規。WebView の画面）
- `app/src/main/assets/pack/`（新規。HTML と data.js だけ git に入れる。画像は入れない）
- `SwitchViewModel.kt`, `CompletionFlowState.kt`, `MainActivity.kt`, `HomeScreen.kt`, `TaskTimerNavHost.kt`, `AppContainer.kt`（つなぎ込みだけ）
- `.gitignore`, `scripts/copy-pack-images.sh`（新規）

触ってはいけない:
- `data/db/`（スキーマ）、`sync/`（D1・Notion への送信）、`timer/`（アラーム）、`OverdueRules.kt` の既存の関数
- `docs/01〜06`

判定のしかた（純関数）:
```
fun earnsPack(startedAt: Long, plannedMinutes: Int, finishPressedAt: Long, extensionCount: Int): Boolean
  = extensionCount == 0 && finishPressedAt < deadlineMillis(startedAt, plannedMinutes)
```
- `finishPressedAt` は「タスクを終了する」を押した時刻。`CompletionFlowState.begin()` で時刻を覚え、`SwitchViewModel.start()` で使う。
- 非常口で閉じた回は、延長0回でも押した時刻が期限を過ぎているので自然に外れる。
- 進行中のセッションが無いまま始めたとき（最初の1件）はもらえない。

## 4. レビュー基準（親が自分で実行して確かめる）

1. `./gradlew testDebugUnitTest` が通る。`RewardPackRulesTest` に次の場合が入っている: 期限の1ms前→もらえる／期限ちょうど→なし／延長1回→なし／`plannedMinutes` と `totalPlannedMinutes` が違っても当初の方で判定。
2. `./gradlew assembleDebug` が通る。
3. `git diff --stat origin/master` に §3 の「触ってはいけない」が出てこない。
4. `git ls-files app/src/main/assets/pack | grep -E '\.(jpg|png|webp)$'` が空（画像を git に入れていない）。
5. 画面の文言に説明文がない（unslop-ui-ja）。ボタンは右下。

実機の確認（Aki）: ① 予定1分で始める ② 30秒で「タスクを終了する」→次を始める ③ ホームのパックのボタンに未開封1 ④ 予定1分で始めて超過画面を出し延長→終える ⑤ 未開封が増えていない。

## 5. ループ

`delegate-investigation` の手順どおり。最大3回で止める。Pixel への導入は Aki の合図まで行わない。

## 6. 変更（2026-12-16 Aki）：1回で同じ弾を3パック

- 1回もらうごとに、弾を無作為に1つ選び、その弾を3パック足す。
- 未開封の弾の並びは保存して、画面を開き直しても変わらないようにする（いままでは開くたびに弾を選び直していた）。
- しくみ：アプリ側は未開封の数だけを +3 する。パックの画面を開いたとき、保存済みの並び（packs）より未開封の数が多ければ、足りない分を「弾を1つ選んで最大3つ」ずつ埋め、すぐ保存し直す。開けたら packs から1つ減らし、未開封の数＝packs の数にそろえる。
- 触るファイル：`data/reward/RewardPackStore.kt`（packs の保存、addUnopened を3つに）、`domain/RewardPackRules.kt`（1回で足す数の定数 3）、`assets/pack/index.html`（stateFromApp と persist）、テスト。
- レビュー基準：§4 の 1〜4 に加え、エミュレータで ①🎁が3増える ②開封画面の未開封の3つが同じ弾 ③画面を閉じて開き直しても弾の並びが変わらない。

## 7. 変更（2026-12-17）：究極レア画像と自動めくり

- 究極レアのカードが、通常版の絵ではなく、専用の究極レアの絵で表示されるようになりました。全8弾の78枚が対象です。
- パックを開けたとき、超ガチレア・究極レア・バディレアも、ほかのカードと同じように約0.4秒で自動でめくれるようになりました。「タップしてめくる」の案内は出ません。めくったあとに次のカードへ進むタップはそのままです。
- 今後カードの弾が増えても画像の対応がずれないよう、カード画像のデータを自動で確かめられるようにしました。

## 7. 変更（2026-12-18 Aki）：超過しても、終えたらもらえる

- 予定時間を超えても、延長しても、タスクを終えて次を始めたら毎回パックがもらえる（1回で同じ弾3パックは §6 のまま）。
- 判定：前のタスク（進行中のセッション）があって、それを終えて次を始めたら `earned = true`。超過・延長・終了ボタンを押した時刻は見ない。
- 進行中のタスクが無いまま始めた回（最初の1件）はもらえない（いままでどおり）。
- 触るファイル：`domain/RewardPackRules.kt`、`RewardPackRulesTest.kt`、`ui/switch/SwitchViewModel.kt`（判定のつなぎ）。使わなくなった延長回数の読み出しと `finishPressedAt` の参照は SwitchViewModel から消してよい。`CompletionFlowState` の `finishPressedAt` は残してよい。
- レビュー基準：testDebugUnitTest と assembleDebug が通る。エミュレータで ①予定内に終える→🎁+3 ②超過画面で延長して終える→🎁+3 ③超過のまま「終える」→🎁+3。

## 8. 変更（2026-12-22 Aki）：連打しても誤タップしない配置と、NEW なしパックの自動開封

### 何が起きるか

| 操作 | 起きること |
|---|---|
| 右下の大きいボタンを押し続ける | 開封 → めくる → 結果 → 登録 → 次のパック、と最後まで進む。ボタンはどの画面でも同じ場所・同じ大きさ |
| 結果や登録の画面に変わった直後に連打が続く | カードの詳細や下のタブは開かない |
| 開けたパックに NEW が1枚もない | めくる→次のパック→開封が自動で続く |
| 開けたパックに NEW がある | NEW でないカードは自動で流れ、NEW のカードで止まる。「次へ」かカードを押すと、次の NEW まで自動で進み、めくり終えたあとの結果→図鑑登録→達成表示→次のパック開封も自動で進む（2026-12-26 Aki） |
| 自動の途中で右上の「止める」 | パックのホームに戻る（めくっていたパックの中身は図鑑・ポイントに入っている） |

- 配置の根拠：親指の届きやすい右下に主ボタンを1つだけ（56px 以上）。戻る・スキップ・止めるは、連打する場所から遠い上側（押せる範囲 48px 以上）。スワイプの操作には必ずボタンの代わりを付ける。

### 実装（触るのは `app/src/main/assets/pack/index.html` だけ。ponytail full：新しい部品・設定・ライブラリを足さない）

1. `.next`：`.pill` に足すクラス。`position:absolute; right:20px; bottom:92px; width:150px; height:60px; z-index:20`（文字は縦中央）。各画面の `.vw` 直下に1つだけ置く。
   - home「開封する」(toCut)。弾の名前と未開封の数は左寄せにし、ボタンと重ねない。
   - cut「開封」→ `finish`。reveal「次へ」→ カードのタップと同じ処理。result「次へ」(toRegister)。`.res` は下に余白を取り、ボタンと重ねない。
   - register「登録」→ 上スワイプと同じ `go`（`busy` で二重に動かさない）。全部登録したら「次のパック」(nextPack)、未開封が0なら「ホームへ」(home)。文言「上にスワイプで登録」は消す。
   - 達成のモーダルの「次へ」も `.next` にして `.modal` 直下に置く。
2. `.skip` は上側へ。戻る＝左上、スキップ・止める＝右上。押せる範囲は 48px 以上。
3. 連打のガード：`screenEl` の capture 段階の click で、前のタップから 700ms 未満かつ `[data-detail]` か `.navbar` へのタップなら止める。dex の画面と詳細を開いている間は対象外。
4. 自動：`openPack` で常に `state.auto = true`（NEW の有無によらず、開封を始めたら自動進行を続ける）。
   - reveal：自動で進めるかはカードごと（`gains[idx]` が new でなければ 600ms で次へ。new のときは止まって確認を待つ）。最後のカードの次は、NEW がなければ結果・登録を飛ばして `nextPack`、NEW があれば `toResult`。右上は「止める」(home)。
   - result：auto のとき 1200ms で `toRegister`（カード詳細を開いている間は止まる）。右上は「止める」(home)。
   - register：auto のとき未登録カードを 450ms ごとに自動で登録し、達成モーダルは 1600ms で閉じ、全部登録したら 900ms で `nextPack`（カード詳細を開いている間は止まる）。右上は「止める」(home)。
   - cut：auto のとき 500ms で `finish`。
   - `nextPack`：未開封があれば cut、なければ home（`auto=false`）。`home` でも `auto=false`。
   - 自動の間は、めくり・次のカード・結果・登録・開封の待ちを3割縮める（2026-12-23 Aki「もう少しだけ早めて」）。レアの演出の長さは変えない。
   - カードを押している間は次へ進まない。離すと進む（2026-12-23 Aki。じっくり見たいとき用）。
5. タイマーは1つの変数（めくる・次のカード・結果・登録の移動と確定・cut の開封・`openPack`）にまとめ、`act` と詳細を開くときと bind のたびに `clearTimeout`。描き直しや「止める」で2重に動かさない。
6. `flip` の途中で画面を離れても壊れないようにする：演出の await を try で包み、終わりに必ず `FLIPPING=false`。画面・パック・カードが変わっていたら何も描かずに抜ける。`openPack` も cut の画面にいるときだけ動く。

### レビュー基準

- `./gradlew testDebugUnitTest assembleDebug` が通る。差分は `index.html` だけ。
- 親がブラウザで実コードを動かし確かめる：①右下だけを連打して NEW 入りパックを最後まで進められ、詳細が開かない ②NEW なしが続くと操作なしで連続開封し、NEW で止まる ③未開封0で home に戻る ④自動・めくり演出の途中で「止める」を押してもエラーが出ず、勝手に開封されない ⑤ボタンの位置が全画面で同じ。
