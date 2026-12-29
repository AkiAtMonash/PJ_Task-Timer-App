// node scripts/hundred-packs.js /path/to/PJ_BudyFight/cards-hundred.json [--official cache.json]
// node scripts/hundred-packs.js --check
// 100の9弾を旧パック（data.js）と同じ形式（公式効果文・フレーバーテキスト・W表記・読み仮名なし弾名）で出力し、整合を検証する。
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const PACK_DIR = path.resolve(__dirname, '../app/src/main/assets/pack');

const unescape = s => s
  .replace(/&nbsp;/g, ' ').replace(/&amp;/g, '&').replace(/&lt;/g, '<').replace(/&gt;/g, '>')
  .replace(/&quot;/g, '"').replace(/&#39;/g, "'").replace(/&#(\d+);/g, (_, n) => String.fromCharCode(+n));

const cleanHtml = s => unescape(String(s)
  .replace(/<br\s*\/?>/gi, '\n')
  .replace(/<([^\x00-\x7f][^<>]*)>/g, '《$1》')
  .replace(/<[^>]+>/g, '')).replace(/\u00a0/g, ' ').trim();

async function fetchOfficialOne(c) {
  const rawUrl = c.detail || ('https://fc-buddyfight.com/cardlist/?cardno=' + c.no);
  const url = rawUrl.replace(/cardno=([^&]+)/, (_, v) => 'cardno=' + v.split('/').map(encodeURIComponent).join('/'));
  const UA = 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Safari/537.36';
  for (let i = 0; i < 4; i++) {
    try {
      const res = await fetch(url, { headers: { 'User-Agent': UA }, signal: AbortSignal.timeout(12000) });
      if (res.status === 404 || res.status === 429 || res.status >= 500) {
        await new Promise(r => setTimeout(r, 3000 * (i + 1)));
        continue;
      }
      if (!res.ok) throw new Error(`${res.status} ${c.no}`);
      const html = await res.text();
      const effM = html.match(/<div class="effect">([\s\S]*?)<\/div>/);
      const flvM = html.match(/<div class="flavor" id="dataFlavor">([\s\S]*?)<\/div>/);
      const x = effM ? cleanHtml(effM[1]).split('\n').map(s => s.trim()).filter(Boolean) : [];
      const rawF = flvM ? cleanHtml(flvM[1]).replace(/\s*\n\s*/g, '　').trim() : '';
      const f = (!rawF || rawF === '-' || rawF === '－') ? '' : rawF;
      return { x: x.length ? x : ['-'], f };
    } catch (e) {
      if (i === 3) throw e;
      await new Promise(r => setTimeout(r, 1000 * (i + 1)));
    }
  }
  throw new Error(`公式ページの取得に失敗: ${c.no}`);
}

function checkParity() {
  const ctx = {};
  const dataJs = fs.readFileSync(path.join(PACK_DIR, 'data.js'), 'utf8');
  const hundredJs = fs.readFileSync(path.join(PACK_DIR, 'hundred.js'), 'utf8');
  const indexHtml = fs.readFileSync(path.join(PACK_DIR, 'index.html'), 'utf8');
  vm.runInNewContext(`${dataJs}\n${hundredJs}\nthis.PRODUCTS=PRODUCTS;this.CARDS=CARDS;`, ctx);

  const errors = [];
  const assert = (cond, msg) => { if (!cond) errors.push(msg); };

  assert(!/c\.f\s*=\s*c\.n/.test(indexHtml), 'index.html にカード名をフレーバーへ代入する処理が残っている');

  const extractObj = name => {
    const m = indexHtml.match(new RegExp(`const ${name} = (\\{[\\s\\S]*?\\});`));
    return m ? vm.runInNewContext(`(${m[1]})`) : null;
  };
  const extractArr = name => {
    const m = indexHtml.match(new RegExp(`const ${name} = (\\[[\\s\\S]*?\\]);`));
    return m ? vm.runInNewContext(`(${m[1]})`) : null;
  };
  const TIER = extractObj('TIER');
  const ICON = extractObj('ICON');
  const RARORDER = extractArr('RARORDER');
  const RARHIGH = extractArr('RARHIGH');
  const allRarities = [...new Set(ctx.CARDS.map(c => c.r))];
  for (const r of allRarities) {
    assert(TIER && r in TIER, `TIER に未定義のレア度: ${r}`);
    assert(ICON && r in ICON, `ICON に未定義のレア度: ${r}`);
    assert(RARORDER && RARORDER.includes(r), `RARORDER に未定義のレア度: ${r}`);
    assert(RARHIGH && RARHIGH.includes(r), `RARHIGH に未定義のレア度: ${r}`);
  }
  assert(RARORDER && RARORDER[0] === '並' && RARORDER.at(-1) === 'シークレット', `RARORDER の並び順が不正: ${JSON.stringify(RARORDER)}`);

  const hunProducts = ctx.PRODUCTS.filter(p => p.id >= 24);
  const hunCards = ctx.CARDS.filter(c => c.e >= 24);
  assert(hunProducts.length === 9, `100の弾数が9でない: ${hunProducts.length}`);
  assert(hunCards.length === 838, `100のカード数が838でない: ${hunCards.length}`);

  const badNames = hunProducts.filter(p => /（[^）]+）/.test(p.name));
  assert(badNames.length === 0, `弾名に読み仮名が残っている: ${badNames.map(p => p.name).join(', ')}`);

  const longWorlds = hunCards.filter(c => /ワールド$/.test(c.w));
  assert(longWorlds.length === 0, `ワールド名が短縮形(〜W)でないカードがある: ${longWorlds.length}件`);

  const withFlavor = hunCards.filter(c => c.f && c.f.trim()).length;
  assert(withFlavor >= 500, `100版のフレーバーテキストが少なすぎる: ${withFlavor}/${hunCards.length}`);
  const fakeFlavor = hunCards.filter(c => c.f === c.n || c.f === '-' || c.f === '－');
  assert(fakeFlavor.length === 0, `不正なフレーバーテキストがある: ${fakeFlavor.slice(0, 5).map(c => c.no).join(', ')}`);

  const emptyX = hunCards.filter(c => !Array.isArray(c.x) || c.x.length === 0);
  assert(emptyX.length === 0, `効果テキストが空配列のカードがある: ${emptyX.length}件`);

  if (errors.length) {
    console.error('NG:\n' + errors.map(e => ' - ' + e).join('\n'));
    process.exit(1);
  }
  console.log(`OK: products=${ctx.PRODUCTS.length}, cards=${ctx.CARDS.length}, hundredWithFlavor=${withFlavor}/${hunCards.length}`);
}

async function generate(args) {
  const input = path.resolve(args[0]);
  const offIdx = args.indexOf('--official');
  const officialMap = offIdx >= 0 ? JSON.parse(fs.readFileSync(path.resolve(args[offIdx + 1]), 'utf8')) : null;
  const bfRoot = path.dirname(input);
  const imgDir = path.join(bfRoot, 'public', 'cardImages', 'jp');
  const { products, cards } = JSON.parse(fs.readFileSync(input, 'utf8'));
  const packs = products.filter(p => p.kind === 'pack' && p.expansion !== 34);
  const data = packs.map(({ expansion: id, name }) => {
    const set = cards.filter(c => c.expansion === id);
    const cleanName = name.replace(/^ハンドレッド /, '').replace(/（[^）]+）(?=」)/g, '');
    return { id, name: cleanName, code: set[0].no.split('/')[0], cover: `cov/${id}.jpg`, count: set.length };
  });
  const isLandscape = file => {
    const p = path.join(imgDir, file);
    if (!fs.existsSync(p)) return false;
    const buf = fs.readFileSync(p);
    return buf.length > 24 && buf.readUInt32BE(0) === 0x89504e47 && buf.readUInt32BE(16) > buf.readUInt32BE(20);
  };
  const targetCards = cards.filter(c => data.some(p => p.id === c.expansion));
  const entries = [];
  for (const c of targetCards) {
    const off = officialMap?.[c.no] || await fetchOfficialOne(c);
    const img = c.image ? path.basename(c.image) : undefined;
    const entry = {
      no: c.no, n: c.name, e: c.expansion, r: c.rarity, t: c.typeJp,
      w: c.world.replace(/ワールド$/, 'W'),
      s: c.size, p: c.pow, c: c.crit, d: c.def,
      x: off.x && off.x.length ? off.x : ['-'],
    };
    if (off.f) entry.f = off.f;
    if (img) {
      entry.i = img;
      if (isLandscape(img)) entry.l = 1;
    }
    entries.push(entry);
  }
  if (data.length !== 9 || entries.length !== 838 || new Set(entries.map(x => x.no)).size !== 838) {
    throw Error('100の収録数を確認');
  }
  fs.writeFileSync(path.join(PACK_DIR, 'hundred.js'),
    'PRODUCTS.push(...' + JSON.stringify(data) + ');\nCARDS.push(...' + JSON.stringify(entries).replaceAll('},{', '},\n{') + ');\n');
  console.log(data.length, entries.length);
  checkParity();
}

const args = process.argv.slice(2);
if (args.includes('--check')) {
  checkParity();
} else if (args[0]) {
  generate(args);
} else {
  console.error('使い方: node scripts/hundred-packs.js --check | <cards-hundred.json> [--official cache.json]');
  process.exit(1);
}
