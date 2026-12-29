// node scripts/hundred-packs.js /path/to/PJ_BudyFight/cards-hundred.json
// 対戦側と同じ番号・数値・効果の要約・画像キーをオフライン用に出力する。
const fs = require('node:fs');
const path = require('node:path');
const input = path.resolve(process.argv[2]);
const bfRoot = path.dirname(input);
const imgDir = path.join(bfRoot, 'public', 'cardImages', 'jp');
const {products, cards} = JSON.parse(fs.readFileSync(input, 'utf8'));
const {D} = require(path.join(bfRoot, 'engine.js')).createGame()._;
const packs = products.filter(p => p.kind === 'pack' && p.expansion !== 34);
const data = packs.map(({expansion:id, name}) => {
  const set = cards.filter(c => c.expansion === id);
  return {id, name:name.replace(/^ハンドレッド /,''), code:set[0].no.split('/')[0], cover:`cov/${id}.jpg`, count:set.length};
});
const isLandscape = file => {
  const p = path.join(imgDir, file);
  if (!fs.existsSync(p)) return false;
  const buf = fs.readFileSync(p);
  return buf.length > 24 && buf.readUInt32BE(0) === 0x89504e47 && buf.readUInt32BE(16) > buf.readUInt32BE(20);
};
const entries = cards.filter(c => data.some(p => p.id === c.expansion)).map(c => {
  const rule = D[c.engineNo];
  if (!rule || rule.name !== c.name || rule.text.includes('固有効果は未対応')) throw Error(c.no);
  const notes = c.engineNo.startsWith('H-') ? rule.text : c.text;
  const img = c.image ? path.basename(c.image) : undefined;
  const entry = {
    no:c.no, n:c.name, e:c.expansion, r:c.rarity, t:c.typeJp, w:c.world, s:c.size, p:c.pow, c:c.crit, d:c.def,
    x:[c.attrs.join('・'),...notes].filter(x=>x&&x!=='-').map(x=>x.replace(/^■/,''))
  };
  if (img) {
    entry.i = img;
    if (isLandscape(img)) entry.l = 1;
  }
  return entry;
});
if(data.length!==9||entries.length!==838||new Set(entries.map(x=>x.no)).size!==838) throw Error('100の収録数を確認');
fs.writeFileSync('app/src/main/assets/pack/hundred.js',
  'PRODUCTS.push(...'+JSON.stringify(data)+');\nCARDS.push(...'+JSON.stringify(entries).replaceAll('},{','},\n{')+');\n');
console.log(data.length, entries.length);
