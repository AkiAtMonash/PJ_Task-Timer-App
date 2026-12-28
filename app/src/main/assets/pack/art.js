// 手元に原画のない番号用の、独自の図案とカード面。
function hundredArt(key, title, pack, info=[], stats='', label=''){
 const seed=[...key].reduce((n,c)=>(31*n+c.charCodeAt(0))>>>0,11);
 const h=pack?800:562, hue=pack?(+key*137)%360:seed%360, cy=pack?347:160;
 const color=(offset,l)=>'hsl('+((hue+offset)%360)+',88%,'+l+'%)';
 const repeat=(n,f)=>Array.from({length:n},(_,i)=>f(i)).join('');
 const text=(x,y,size,str,fill='white',bold=700)=>'<text x="'+x+'" y="'+y+'" text-anchor="middle" fill="'+fill+'" font-size="'+size+'" font-weight="'+bold+'">'+String(str).replaceAll('&','&amp;').replaceAll('<','&lt;')+'</text>';
 const facets=pack?5+(+key%6):5+seed%8;
 const lines=info.flatMap(s=>String(s).match(/.{1,20}/gu)||[]);
 const step=Math.min(22,168/Math.max(1,lines.length));
 const svg=`<svg xmlns="http://www.w3.org/2000/svg" width="400" height="${h}" viewBox="0 0 400 ${h}" font-family="sans-serif">
 <defs><radialGradient id="sky"><stop stop-color="${color(15,68)}"/><stop offset=".45" stop-color="${color(0,32)}"/><stop offset="1" stop-color="#071026"/></radialGradient>
 <linearGradient id="foil" x2="1" y2=".6"><stop stop-color="#6281a9"/><stop offset=".25" stop-color="#efffff"/><stop offset=".55" stop-color="${color(65,65)}"/><stop offset=".8" stop-color="white"/><stop offset="1" stop-color="#acc5d2"/></linearGradient></defs>
 <rect width="400" height="${h}" fill="url(#sky)"/>
 <g transform="translate(200 ${cy}) scale(${pack?1:.62})">
 ${repeat(42,i=>`<path d="M-2 -50L${i%5*8} -550L12 -370Z" transform="rotate(${i*137})" fill="${color(i*3,75)}" opacity=".23"/>`)}
 ${repeat(3,i=>`<circle r="${135+i*24}" stroke="url(#foil)" stroke-width="${i+1}" fill="none" stroke-dasharray="${i===1?'2 8':'100 9'}"/>`)}
 ${repeat(facets,i=>`<g transform="rotate(${i*360/facets})"><path d="M0 -210 L41 -54 L0 -14 L-37 -78Z" fill="url(#foil)" stroke="#fff"/><path d="M0 -197 L0 -29 L-31 -76Z" fill="${color(35,30)}"/><path d="M0 -175 L30 -59 L0 -93Z" fill="${color(0,57)}"/></g>`)}
 <circle r="48" fill="#08122a" stroke="url(#foil)" stroke-width="6"/><path d="M0 -40L12 -9L33 0L10 10L0 40L-10 10L-33 0L-12 -9Z" fill="white"/></g>
 ${pack?repeat(2,i=>`<rect y="${i*766}" width="400" height="34" fill="url(#foil)"/><path d="M0 ${i*766+17}H400" stroke="#06112d" stroke-dasharray="3 5" stroke-width="31" opacity=".4"/>`)+text(200,96,22,label)+text(200,167,76,'100','url(#foil)',900)+text(200,625,Math.min(39,360/title.length),title)+text(200,690,19,'H U N D R E D')+text(200,736,17,'5 CARDS')
 :`<rect x="6" y="6" width="388" height="550" rx="12" stroke="url(#foil)" stroke-width="5" fill="none"/>
 ${text(200,39,18,label)}<path d="M11 262H389V547H11Z" fill="#091830" opacity=".95"/>
 ${text(200,296,Math.min(26,364/title.length),title)}${text(200,326,17,stats,'#92f2ff')}
 ${lines.map((s,i)=>text(200,352+i*step,Math.min(17,step*.9),s,'#f4faff',500)).join('')}
 ${text(200,535,16,key,'#cddbf5')}`}</svg>`;
 return 'data:image/svg+xml,'+encodeURIComponent(svg).replaceAll("'",'%27').replaceAll('(','%28').replaceAll(')','%29');
}
function cardFace(c){
 const stats=[['サイズ',c.size],['攻',c.pow],['打',c.crit],['防',c.def]].filter(([,v])=>v!=null).map(([k,v])=>k+v).join('　');
 return hundredArt(c.engineNo||c.id||c.no,c.name,false,c.text||[],stats,[c.world,c.typeJp,c.rarity].filter(Boolean).join(' ・ '));
}
