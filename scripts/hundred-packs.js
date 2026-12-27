// node scripts/hundred-packs.js /path/to/cards-hundred.json
const fs = require('node:fs');
const {products,cards}=JSON.parse(fs.readFileSync(process.argv[2],'utf8'));
const packs=products.filter(p=>p.kind==='pack' && p.expansion!==34);
const data=packs.map(({expansion:id,name})=>{
  const set=cards.filter(c=>c.expansion===id);
  return {id,name:name.replace(/^ハンドレッド /,''),code:set[0].no.split('/')[0],count:set.length};
});
const entries=cards.filter(c=>data.some(p=>p.id===c.expansion)).map(c=>({
  no:c.no,n:c.name,e:c.expansion,r:c.rarity,t:c.typeJp,w:c.world,s:c.size,p:c.pow,c:c.crit,d:c.def,x:[c.attrs.join('・'),...c.text].filter(x=>x&&x!=='-')
}));
fs.writeFileSync('app/src/main/assets/pack/hundred.js',
  'PRODUCTS.push(...'+JSON.stringify(data)+');\nCARDS.push(...'+JSON.stringify(entries).replaceAll('},{','},\n{')+');\n');
console.log(data.length,entries.length);
