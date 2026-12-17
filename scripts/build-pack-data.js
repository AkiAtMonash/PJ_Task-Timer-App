#!/usr/bin/env node
"use strict";

// 褒美パックのカード画像データ（data.js の i と sets/s*.json）を生成・同期・検証する。
// 既存の data.js から PRODUCTS と各カードのフィールド（f を含む）をそのまま引き継ぎ、i だけを更新する。

const fs = require("fs");
const os = require("os");
const path = require("path");
const { execFileSync } = require("child_process");

const REPO_ROOT = path.resolve(__dirname, "..");
const CWEBP = "/opt/homebrew/bin/cwebp";

const DEFAULTS = {
  catalog: "/Users/from20261118/Desktop/PJ_buddyfight-app/cards-pre100.json",
  images: "/Users/from20261118/Desktop/PJ_buddyfight-app/public/cardImages/jp",
  packDir: path.join(REPO_ROOT, "app/src/main/assets/pack"),
  distDir: "/Users/from20261118/dev/knowledge-base/PJ_task-timer-app/06_large/褒美パック見本/dist",
  quality: 85,
};

function parseArgs(argv) {
  const opts = { ...DEFAULTS, check: false, force: false, syncDist: false };
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    const needValue = () => {
      if (i + 1 >= argv.length) {
        console.error(`引数の値がありません: ${arg}`);
        process.exit(1);
      }
      return argv[++i];
    };
    switch (arg) {
      case "--catalog": opts.catalog = needValue(); break;
      case "--images": opts.images = needValue(); break;
      case "--pack-dir": opts.packDir = needValue(); break;
      case "--dist-dir": opts.distDir = needValue(); break;
      case "--quality": {
        const q = Number(needValue());
        if (!Number.isInteger(q) || q < 1 || q > 100) {
          console.error(`--quality は 1〜100 の整数にしてください`);
          process.exit(1);
        }
        opts.quality = q;
        break;
      }
      case "--check": opts.check = true; break;
      case "--force": opts.force = true; break;
      case "--sync-dist": opts.syncDist = true; break;
      default:
        console.error(`不明な引数です: ${arg}`);
        process.exit(1);
    }
  }
  return opts;
}

// 既存 files と同じ、区切りに空白を入れた JSON 形式（Python の json.dumps(ensure_ascii=False) 相当）で出力する。
function serialize(value) {
  if (value === null) return "null";
  if (Array.isArray(value)) return "[" + value.map(serialize).join(", ") + "]";
  if (typeof value === "object") {
    return "{" + Object.keys(value).map(k => JSON.stringify(k) + ": " + serialize(value[k])).join(", ") + "}";
  }
  return JSON.stringify(value);
}

function readDataJs(dataJsPath) {
  const text = fs.readFileSync(dataJsPath, "utf8");
  const m = text.match(/^const PRODUCTS=([\s\S]*);\nconst CARDS=([\s\S]*);\n$/);
  if (!m) throw new Error(`data.js の形式が想定と違います: ${dataJsPath}`);
  const products = JSON.parse(m[1]);
  const cards = JSON.parse(m[2]);
  return { products, cards };
}

function readSet(packDir, pid) {
  const p = path.join(packDir, "sets", `s${pid}.json`);
  if (!fs.existsSync(p)) return {};
  const raw = fs.readFileSync(p, "utf8");
  return raw.trim() ? JSON.parse(raw) : {};
}

function resolveImageName(card, catalogByNo, imageSet) {
  const candidates = [];
  const cat = catalogByNo.get(card.no);
  if (cat && cat.image) {
    const base = path.basename(cat.image);
    candidates.push(base);
    if (base.endsWith("_w.png")) candidates.push(base.replace(/_w\.png$/, ".png"));
  }
  const slash = card.no.match(/^([^/]+)\/(.+)$/);
  if (slash) {
    const setPart = slash[1];
    const numPart = slash[2];
    candidates.push(`${setPart.toLowerCase().replace(/_/g, "")}_${numPart.toLowerCase()}.png`);
    const prefixDigits = setPart.match(/^([A-Za-z]+)(\d+)$/);
    if (prefixDigits) {
      candidates.push(`${prefixDigits[1].toLowerCase()}_${prefixDigits[2]}_${numPart.toLowerCase()}.png`);
    }
  }
  return candidates.find(name => imageSet.has(name)) || null;
}

function convertToWebpDataUrl(srcPng, quality) {
  const tmp = path.join(
    os.tmpdir(),
    `pack-data-${process.pid}-${Date.now()}-${Math.random().toString(36).slice(2)}.webp`
  );
  try {
    execFileSync(CWEBP, ["-q", String(quality), "-quiet", srcPng, "-o", tmp], { stdio: ["ignore", "ignore", "pipe"] });
    const b64 = fs.readFileSync(tmp).toString("base64");
    return `data:image/webp;base64,${b64}`;
  } finally {
    try { fs.unlinkSync(tmp); } catch (_) { /* 既に無ければ何もしない */ }
  }
}

function checkConsistency(dataJsPath, packDir) {
  const { cards } = readDataJs(dataJsPath);
  const problems = [];
  const sets = new Map();

  // 1. 全カードに非空の i がある
  const emptyI = cards.filter(c => typeof c.i !== "string" || c.i.trim() === "");
  if (emptyI.length) problems.push(`c.i が空のカード: ${emptyI.length}件（${emptyI.slice(0, 5).map(c => c.no).join(", ")}）`);

  const pids = [...new Set(cards.map(c => c.e))];
  for (const pid of pids) sets.set(pid, readSet(packDir, pid));

  // 2. 全件の c.i が sets/s<e>.json に存在する
  const missing = cards.filter(c => c.i && !(c.i in sets.get(c.e)));
  if (missing.length) {
    problems.push(`sets に無い c.i: ${missing.length}件（${missing.slice(0, 5).map(c => `${c.no}:${c.i}`).join(", ")}）`);
  }

  // 3. 異なる c.no 同士で同じ c.i を共有していない
  const byKey = new Map();
  for (const c of cards) {
    if (!c.i) continue;
    if (!byKey.has(c.i)) byKey.set(c.i, []);
    byKey.get(c.i).push(c.no);
  }
  const keyDups = [...byKey.entries()].filter(([, nos]) => nos.length > 1);
  if (keyDups.length) {
    problems.push(`c.i の重複: ${keyDups.length}種類（${keyDups.slice(0, 5).map(([k, nos]) => `${k}: ${nos.join("/")}`).join(", ")}）`);
  }

  // 4. 同じ弾の中で、異なる c.no 同士が同じ base64 文字列を共有していない
  const dupImages = [];
  for (const pid of pids) {
    const set = sets.get(pid);
    const seen = new Map();
    for (const c of cards.filter(card => card.e === pid)) {
      if (!c.i) continue;
      const data = set[c.i];
      if (data === undefined) continue;
      if (seen.has(data) && seen.get(data) !== c.no) {
        dupImages.push(`${c.no} と ${seen.get(data)}（s${pid}.json）`);
      } else if (!seen.has(data)) {
        seen.set(data, c.no);
      }
    }
  }
  if (dupImages.length) {
    problems.push(`同じ弾で同一 base64 の画像: ${dupImages.length}件（${dupImages.slice(0, 5).join(", ")}）`);
  }

  // 5. 究極レアは全件 _sNNN.png のキーを使う
  const ultimates = cards.filter(c => c.r === "究極レア");
  const badUltimates = ultimates.filter(c => !(typeof c.i === "string" && /_s\d+\.png$/.test(c.i)));
  if (badUltimates.length) {
    problems.push(`究極レアで _sNNN.png でないキー: ${badUltimates.length}件（${badUltimates.slice(0, 5).map(c => `${c.no}:${c.i}`).join(", ")}）`);
  }

  // 6. フレーバーテキストを持つカードが687件以上
  const withFlavor = cards.filter(c => typeof c.f === "string" && c.f.trim() !== "").length;
  if (withFlavor < 687) {
    problems.push(`フレーバーテキストを持つカードが不足: ${withFlavor}件（687件以上必要）`);
  }

  if (problems.length) {
    for (const p of problems) console.error(`NG: ${p}`);
    return false;
  }
  console.log(
    `OK: ${cards.length}カード / ${byKey.size}ユニークキー / 欠損0 / 重複0 / 同一base64 0 / ` +
    `究極レア${ultimates.length}件すべて_sNNN.png / フレーバーテキスト${withFlavor}件`
  );
  return true;
}

function main() {
  const opts = parseArgs(process.argv.slice(2));
  const dataJsPath = path.join(opts.packDir, "data.js");

  if (opts.check) {
    let ok = false;
    try { ok = checkConsistency(dataJsPath, opts.packDir); }
    catch (e) { console.error(`NG: ${e.message}`); }
    process.exit(ok ? 0 : 1);
  }

  const catalog = JSON.parse(fs.readFileSync(opts.catalog, "utf8"));
  const catalogCards = Array.isArray(catalog) ? catalog : catalog.cards;
  if (!Array.isArray(catalogCards)) throw new Error(`カタログに cards 配列がありません: ${opts.catalog}`);
  const catalogByNo = new Map(catalogCards.map(c => [c.no, c]));
  const imageSet = new Set(fs.readdirSync(opts.images));

  const { products, cards } = readDataJs(dataJsPath);

  const unresolved = [];
  for (const card of cards) {
    const name = resolveImageName(card, catalogByNo, imageSet);
    if (!name) unresolved.push(card.no);
    else card.i = name;
  }
  if (unresolved.length) {
    console.error(`画像ファイルが見つからないカードが ${unresolved.length}件あります:`);
    for (const no of unresolved) console.error(`  ${no}`);
    process.exit(1);
  }

  const setsDir = path.join(opts.packDir, "sets");
  fs.mkdirSync(setsDir, { recursive: true });
  const pids = [...new Set(cards.map(c => c.e))];
  const sets = new Map();
  for (const pid of pids) sets.set(pid, readSet(opts.packDir, pid));

  const touched = new Set();
  let converted = 0;
  for (const card of cards) {
    const set = sets.get(card.e);
    if (!opts.force && Object.prototype.hasOwnProperty.call(set, card.i)) continue;
    const srcPng = path.join(opts.images, card.i);
    set[card.i] = convertToWebpDataUrl(srcPng, opts.quality);
    touched.add(card.e);
    converted++;
  }

  for (const pid of pids) {
    const set = sets.get(pid);
    const outPath = path.join(setsDir, `s${pid}.json`);
    if (touched.has(pid) || !fs.existsSync(outPath)) {
      fs.writeFileSync(outPath, serialize(set));
    }
  }

  const dataJs = `const PRODUCTS=${serialize(products)};\nconst CARDS=${serialize(cards)};\n`;
  fs.writeFileSync(dataJsPath, dataJs);

  if (opts.syncDist) {
    const distSets = path.join(opts.distDir, "sets");
    fs.mkdirSync(distSets, { recursive: true });
    for (const pid of pids) {
      const src = path.join(setsDir, `s${pid}.json`);
      const dst = path.join(distSets, `s${pid}.json`);
      fs.copyFileSync(src, dst);
    }
    console.log(`dist/sets へ同期: ${distSets}`);
  }

  console.log(`カード ${cards.length}件 / 究極レア ${cards.filter(c => c.r === "究極レア").length}件 / WebP 変換 ${converted}件`);
  const ok = checkConsistency(dataJsPath, opts.packDir);
  process.exit(ok ? 0 : 1);
}

main();
