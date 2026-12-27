# 100と気になったカード
- ~/dev/PJ_Task-Timer-App/.worktrees/hundred-interest、feat/hundred-pack。対戦側は ~/dev/PJ_BudyFight/.worktrees/hundred-interest、feat/hundred-interest。
- 9弾838番号の抽選・図鑑、NEWと図鑑からのマーク、保存、ホームから番号のコピーに対応。A/B/Cはホームで切り替える。対戦アプリの「気になったカード一覧」へ貼り付ける。既存素材のないカードとパックは文字表示。
- 初回ビルド、単体、仮想Pixelの開始・延長・非常口、仮想PixelのBのマークと再表示、ブラウザの3案の引継ぎを確認。実機・本番記録には触れていない。
- 対戦側のカード一覧更新後は node scripts/hundred-packs.js ../../../PJ_BudyFight/.worktrees/hundred-interest/cards-hundred.json で更新し、再度ビルドと確認。画像データは既存アプリのものを作業場所へコピー済み。
