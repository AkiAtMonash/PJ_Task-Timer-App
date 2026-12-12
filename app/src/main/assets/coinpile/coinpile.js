// ホームの背景に、今月の小銭の硬貨とお札を3Dで降らせて積もらせる（見本 v12 の A「軽くした版」を移したもの）。
// アプリ（Kotlin）とは window.CoinPile（JS → アプリ）と window.coinPile（アプリ → JS）でやりとりする。
//   coinPile.start({pieces:[1000,500,...], target:14593, seed:1})  タスク開始の演出を始める
//   coinPile.show(snapshotJson)                                   止まった山をそのまま描く（物理は動かさない）
//   CoinPile.onCount(shown)  数え上げの途中の額      CoinPile.onDone(snapshotJson)  降り終わった（山を保存してもらう）
import * as THREE from "./three.module.min.js";
import * as CANNON from "./cannon-es.js";

const W = 392 / 30;                          // 画面の幅（1＝30px）
const SIZE = 1.7;                            // 硬貨とお札の大きさ（見本 v12 と同じ）
const G = 40, CAP = .88, MAX_LIVE = 40, COUNT_FRAMES = 70;
const TH = 30 * Math.PI / 180;               // カメラの見下ろす角度
const COIN = {
  500: { mm: 26.5, c: "#C9B37A", e: "#7E6D42", h: "#EFE3B8" }, 100: { mm: 22.6, c: "#C4C4C4", e: "#7A7A7A", h: "#F2F2F2" },
  50: { mm: 21, c: "#CFCFCF", e: "#808080", h: "#F5F5F5", hole: 1 }, 10: { mm: 23.5, c: "#B9785A", e: "#6E412D", h: "#E0A88A" },
  5: { mm: 22, c: "#D1B45A", e: "#7E6A30", h: "#F1DE98", hole: 1 }, 1: { mm: 20, c: "#DADADA", e: "#9A9A9A", h: "#FFFFFF" },
};
const coinR = d => COIN[d].mm / 30 * SIZE, coinT = d => coinR(d) * .16;
const BW = 4.0 * SIZE, BD = 2.0 * SIZE, BT = .025;
const D = Math.max(4.5, BW * 1.25);          // 奥行き（お札が前後の壁に挟まって立たない幅）

const bridge = window.CoinPile || { onCount() {}, onDone() {} };
const canvas = document.getElementById("pile");
const renderer = new THREE.WebGLRenderer({ canvas, alpha: true, antialias: true });
renderer.setPixelRatio(Math.min(2, window.devicePixelRatio || 1));
renderer.shadowMap.enabled = true; renderer.shadowMap.type = THREE.PCFSoftShadowMap;
const scene = new THREE.Scene();
scene.add(new THREE.HemisphereLight(0xffffff, 0x303030, 1.4));
const sun = new THREE.DirectionalLight(0xffffff, 2.4); sun.position.set(-2, 40, 16); sun.castShadow = true; sun.shadow.mapSize.set(1024, 1024);
Object.assign(sun.shadow.camera, { left: -16, right: 16, top: 24, bottom: -24, near: 1, far: 120 }); sun.shadow.bias = -.0005;
sun.target.position.set(W / 2, 8, 0); scene.add(sun, sun.target);
const floorMesh = new THREE.Mesh(new THREE.PlaneGeometry(60, 30), new THREE.ShadowMaterial({ opacity: .55 }));
floorMesh.rotation.x = -Math.PI / 2; floorMesh.receiveShadow = true; scene.add(floorMesh);

// 硬貨の面は額ごとに絵を描いて貼る。縁は少し金属らしく
function coinTexture(d) {
  const c = COIN[d], cv = document.createElement("canvas"); cv.width = cv.height = 128; const x = cv.getContext("2d");
  const g = x.createRadialGradient(44, 40, 6, 64, 64, 64); g.addColorStop(0, c.h); g.addColorStop(.6, c.c); g.addColorStop(1, c.e);
  x.fillStyle = g; x.fillRect(0, 0, 128, 128);
  x.strokeStyle = c.e; x.lineWidth = 5; x.beginPath(); x.arc(64, 64, 52, 0, 7); x.stroke();
  if (c.hole) { x.fillStyle = "#0b0b0b"; x.beginPath(); x.arc(64, 64, 17, 0, 7); x.fill(); }
  else { x.fillStyle = c.e; x.font = "700 40px monospace"; x.textAlign = "center"; x.textBaseline = "middle"; x.fillText(String(d), 64, 66); }
  const t = new THREE.CanvasTexture(cv); t.colorSpace = THREE.SRGBColorSpace; return t;
}
const mats = {};
for (const d of [500, 100, 50, 10, 5, 1]) {
  const side = new THREE.MeshStandardMaterial({ color: COIN[d].e, metalness: .35, roughness: .45 });
  const face = new THREE.MeshStandardMaterial({ map: coinTexture(d), metalness: .25, roughness: .5 });
  mats[d] = [side, face, face];
}
const billTex = new THREE.TextureLoader().load("bill_1000.jpg", () => render()); billTex.colorSpace = THREE.SRGBColorSpace;
const bface = new THREE.MeshStandardMaterial({ map: billTex, roughness: .85, color: 0xbfbfb0 }), bedge = new THREE.MeshStandardMaterial({ color: 0xd8d4c4, roughness: .9 });
mats[1000] = [bedge, bedge, bface, bface, bedge, bedge];

// 同じ額の硬貨（とお札）はまとめて1回で描く
const inst = {};
function instFor(d) {
  if (!inst[d]) {
    const geo = d === 1000 ? new THREE.BoxGeometry(BW, BT, BD) : new THREE.CylinderGeometry(coinR(d), coinR(d), coinT(d), 40);
    const im = new THREE.InstancedMesh(geo, mats[d], 420); im.castShadow = im.receiveShadow = true; im.frustumCulled = false;
    im.instanceMatrix.setUsage(THREE.DynamicDrawUsage); im.count = 0; scene.add(im); inst[d] = im;
  }
  return inst[d];
}

let camera = null, H = 30, s0 = 0;
function layout() {
  const w = window.innerWidth || 1, h = window.innerHeight || 1;
  renderer.setSize(w, h, false);
  H = W * h / w;                               // 画面の高さ（幅 W に換算）
  const u = new THREE.Vector3(0, Math.cos(TH), -Math.sin(TH)), dir = new THREE.Vector3(0, -Math.sin(TH), -Math.cos(TH));
  s0 = -(D / 2) * Math.sin(TH);                // 床の手前の縁を画面の下にそろえる
  const c = new THREE.Vector3(W / 2, 0, 0).addScaledVector(u, s0 + H / 2).addScaledVector(dir, -80);
  camera = new THREE.OrthographicCamera(-W / 2, W / 2, H / 2, -H / 2, 1, 300);
  camera.position.copy(c); camera.up.copy(u); camera.lookAt(c.clone().add(dir));
}
layout();

// ---------- 物理（cannon-es） ----------
function qrot(q, v) { const { x, y, z, w } = q, ix = w * v.x + y * v.z - z * v.y, iy = w * v.y + z * v.x - x * v.z, iz = w * v.z + x * v.y - y * v.x, iw = -x * v.x - y * v.y - z * v.z;
  return { x: ix * w + iw * -x + iy * -z - iz * -y, y: iy * w + iw * -y + iz * -x - ix * -z, z: iz * w + iw * -z + ix * -y - iy * -x }; }
function qfromEuler(a, b, c) { const c1 = Math.cos(a / 2), s1 = Math.sin(a / 2), c2 = Math.cos(b / 2), s2 = Math.sin(b / 2), c3 = Math.cos(c / 2), s3 = Math.sin(c / 2);
  return { x: s1 * c2 * c3 + c1 * s2 * s3, y: c1 * s2 * c3 - s1 * c2 * s3, z: c1 * c2 * s3 + s1 * s2 * c3, w: c1 * c2 * c3 - s1 * s2 * s3 }; }

let sim = null, raf = 0, last = 0;
function makeSim(pieces, seed) {
  let x = (seed % 2147483647) || 7; const rnd = () => ((x = (x * 1103515245 + 12345) % 2147483648) / 2147483648);
  const w = new CANNON.World({ gravity: new CANNON.Vec3(0, -G, 0) }); w.allowSleep = true; w.broadphase = new CANNON.SAPBroadphase(w);
  w.solver.iterations = 12; w.defaultContactMaterial.friction = .45; w.defaultContactMaterial.restitution = .15;
  const floor = new CANNON.Body({ type: CANNON.Body.KINEMATIC, shape: new CANNON.Box(new CANNON.Vec3(W * 2, 1, D * 2)) }); floor.position.set(W / 2, -1, 0); w.addBody(floor);
  const wall = (px, py, pz, hx, hy, hz) => { const b = new CANNON.Body({ mass: 0, shape: new CANNON.Box(new CANNON.Vec3(hx, hy, hz)) }); b.position.set(px, py, pz); b.isWall = true; w.addBody(b); };
  const HH = H * 6; wall(-1, 0, 0, 1, HH, D * 2); wall(W + 1, 0, 0, 1, HH, D * 2); wall(W / 2, 0, -D / 2 - 1, W * 2, HH, 1); wall(W / 2, 0, D / 2 + 1, W * 2, HH, 1);
  const gap = Math.max(1.2, Math.min(10, 150 / Math.max(1, pieces.length)));
  const queue = pieces.map((d, i) => ({ d, wait: Math.round(i * gap) + 1 }));
  return { w, floor, objs: [], queue, rnd, calm: 0, landedSum: 0 };
}
function spawn(S, d) {
  const r = S.rnd, x = W / 2 + (r() + r() + r() - 1.5) * W * .6, xx = Math.max(1.3, Math.min(W - 1.3, x)), z = (r() - .5) * D * .3, y = H + 3 + r() * 2;
  let b;
  if (d === 1000) { const q = qfromEuler((r() - .5) * .6, r() * 6.28, (r() - .5) * .6);
    b = new CANNON.Body({ mass: BW * BD * BT * 2, shape: new CANNON.Box(new CANNON.Vec3(BW / 2, BT / 2, BD / 2)), linearDamping: .02, angularDamping: .5, sleepSpeedLimit: .4, sleepTimeLimit: .5 });
    b.position.set(Math.max(BW / 2 + .1, Math.min(W - BW / 2 - .1, xx)), y, 0); b.quaternion.set(q.x, q.y, q.z, q.w); }
  else { const q = qfromEuler((r() - .5) * 2.4, r() * 6.28, (r() - .5) * 2.4), rr = coinR(d), t = coinT(d);
    b = new CANNON.Body({ mass: rr * rr * t * 6, shape: new CANNON.Cylinder(rr, rr, t, 10), linearDamping: .05, angularDamping: .15, sleepSpeedLimit: .4, sleepTimeLimit: .4 });
    b.position.set(xx, y, z); b.quaternion.set(q.x, q.y, q.z, q.w); }
  S.w.addBody(b); S.objs.push({ d, b, t: 0, slow: 0, landed: false, frozen: false });
}
// お札：紙に当たる空気の抵抗。面に垂直な速さに逆らう力を、進む向きへ少しずらした所にかけると、ひらひら舞う
function air(ob) {
  const b = ob.b, v = b.velocity, n = qrot(b.quaternion, { x: 0, y: 1, z: 0 }), p = b.position;
  const vn = v.x * n.x + v.y * n.y + v.z * n.z, k = 4.5 * b.mass, m = .05 * b.mass;
  const vt = { x: v.x - vn * n.x, y: v.y - vn * n.y, z: v.z - vn * n.z }, vl = Math.hypot(vt.x, vt.y, vt.z) || 1, off = .22 * BW / 2;
  b.applyForce(new CANNON.Vec3(-k * vn * n.x - m * vt.x, -k * vn * n.y - m * vt.y, -k * vn * n.z - m * vt.z), new CANNON.Vec3(vt.x / vl * off, vt.y / vl * off, vt.z / vl * off));
}
// 床か、固めたものの上に乗っているもの（壁に寄りかかっているだけのものは数えない）
function supported(S) {
  const set = new Set(), base = b => b === S.floor || ((b.type & CANNON.Body.STATIC) && !b.isWall);
  for (const c of S.w.contacts) { if (base(c.bi)) set.add(c.bj); if (base(c.bj)) set.add(c.bi); }
  return set;
}
function frame(S) {
  for (const q of S.queue) q.wait--;
  let live = S.objs.filter(o => !o.landed).length;
  for (let i = 0; i < S.queue.length; i++) { const q = S.queue[i]; if (q.wait > 0) continue; if (live >= MAX_LIVE) break; spawn(S, q.d); live++; S.queue.splice(i, 1); i--; }
  for (const ob of S.objs) if (ob.d === 1000 && !ob.landed) air(ob);
  S.w.step(1 / 120); S.w.step(1 / 120);
  const on = supported(S);
  for (const ob of S.objs) { if (ob.landed) continue; ob.t++; const v = ob.b.velocity, sp = Math.hypot(v.x, v.y, v.z);
    if (((ob.t > 15 && sp < .6) || ob.b.sleepState === 2) && on.has(ob.b)) ob.slow++; else ob.slow = 0;
    if (ob.slow >= 6 || ob.t > (ob.d === 1000 ? 420 : 300)) { ob.landed = true; S.landedSum += ob.d; } }
  // 止まったものはその場に固めて物理の計算から外す（山が大きくなっても重くならない）
  for (const ob of S.objs) { if (!ob.landed || ob.frozen) continue;
    if (!on.has(ob.b)) { ob.still = 0; ob.lt = 0; continue; }
    ob.lt = (ob.lt || 0) + 1; const v = ob.b.velocity;
    if (Math.hypot(v.x, v.y, v.z) < .8 || ob.b.sleepState === 2) ob.still = (ob.still || 0) + 1; else ob.still = 0;
    if (ob.still >= 12 || ob.lt >= 60) { const b = ob.b; b.type = CANNON.Body.STATIC; b.mass = 0; b.updateMassProperties(); b.velocity.set(0, 0, 0); b.angularVelocity.set(0, 0, 0); b.aabbNeedsUpdate = true; ob.frozen = true; } }
  // 多い月：固めた山の頭が上限を超えたら、床ごとゆっくり沈める（消して飛ばさない）
  let top = S.floor.position.y + 1; for (const ob of S.objs) if (ob.frozen) top = Math.max(top, ob.b.position.y);
  const over = top > H * CAP;
  S.floor.velocity.set(0, over ? -2.5 : 0, 0);
  if (over) for (const ob of S.objs) if (ob.frozen) { ob.b.position.y -= 2.5 / 60; ob.b.aabbNeedsUpdate = true; }
  for (let i = S.objs.length - 1; i >= 0; i--) if (S.objs[i].b.position.y < -6) { S.w.removeBody(S.objs[i].b); S.objs.splice(i, 1); }
  const busy = S.queue.length > 0 || S.objs.some(o => !o.landed); S.calm = busy ? 0 : S.calm + 1;
  return busy;
}

// ---------- 描く ----------
const m4 = new THREE.Matrix4(), p3 = new THREE.Vector3(), q3 = new THREE.Quaternion(), one = new THREE.Vector3(1, 1, 1);
function draw(list, floorY) {
  for (const k in inst) inst[k].count = 0;
  for (const [d, x, y, z, qx, qy, qz, qw] of list) { const im = instFor(d); p3.set(x, y, z); q3.set(qx, qy, qz, qw); m4.compose(p3, q3, one); im.setMatrixAt(im.count++, m4); }
  for (const k in inst) inst[k].instanceMatrix.needsUpdate = true;
  floorMesh.position.y = floorY + .001;
  render();
}
function render() { renderer.render(scene, camera); }
const r3 = v => Math.round(v * 1000) / 1000;
function listOf(S) { return S.objs.map(o => { const p = o.b.position, q = o.b.quaternion; return [o.d, r3(p.x), r3(p.y), r3(p.z), r3(q.x), r3(q.y), r3(q.z), r3(q.w)]; }); }

let shown = null, countFrame = 0, target = 0, total = 0;
function report(v) { if (v !== shown) { shown = v; bridge.onCount(v); } }
function loop(now) {
  const steps = last ? Math.max(1, Math.min(2, Math.round((now - last) / 16.7))) : 1; last = now;
  if (!sim) {                                   // マイナスの月・山が空の月：硬貨は降らせず、時間で数えるだけ
    countFrame += steps; report(Math.trunc(target * Math.min(1, countFrame / COUNT_FRAMES)));
    if (countFrame < COUNT_FRAMES) { raf = requestAnimationFrame(loop); return; }
    raf = 0; bridge.onDone(JSON.stringify({ floor: 0, pieces: [] })); return;
  }
  let busy = true; for (let i = 0; i < steps; i++) busy = frame(sim);
  const floorY = sim.floor.position.y + 1;
  draw(listOf(sim), floorY);
  report(busy ? Math.trunc(target * sim.landedSum / total) : target);
  if (busy || sim.calm < 40) { raf = requestAnimationFrame(loop); return; }
  raf = 0; const snap = JSON.stringify({ floor: r3(floorY), pieces: listOf(sim) }); sim = null; bridge.onDone(snap);
}

window.coinPile = {
  start({ pieces, target: t, seed }) {
    if (raf) cancelAnimationFrame(raf); raf = 0; last = 0; shown = null; countFrame = 0;
    layout(); draw([], 0);
    target = t; total = t > 0 ? pieces.reduce((a, b) => a + b, 0) : 0;
    sim = t > 0 && pieces.length ? makeSim(pieces, seed) : null;
    report(0); raf = requestAnimationFrame(loop);
  },
  show(json) {
    if (raf) cancelAnimationFrame(raf); raf = 0; sim = null;
    layout(); const s = JSON.parse(json); draw(s.pieces || [], s.floor || 0);
  },
};
window.addEventListener("resize", () => { layout(); render(); });
if (bridge.onReady) bridge.onReady();
