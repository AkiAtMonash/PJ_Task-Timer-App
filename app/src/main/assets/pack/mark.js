function starred(){return state.marks}
function toBrowser(){RewardPack.openDecks([...state.marks].join(','))}
window.receiveMarks = ({marks})=>{
 state.marks=new Set(marks);
 document.querySelectorAll('[data-mark]').forEach(b=>b.repaint());
 const home=document.querySelector('.home-decks');
 if(home)home.textContent='★ '+starred().size+'　デッキ作成・対戦へ';
};
function button(text, cls, click){
 const b=document.createElement('button');
 b.textContent=text;b.className=cls;b.onclick=e=>{e.stopPropagation();click()};return b;
}
function addControls(){
 const surface=view.querySelector('.vw');
 const detail=state.detail;
 const fresh=state.screen==='reveal' && state.flipped && state.cur.gains[state.idx].kind==='new';
 if(!surface)return;
 if(!detail && state.screen==='home'){
  surface.style.setProperty('--header-end',(surface.querySelector('.home-top').offsetHeight+5)+'px');
  surface.append(button('★ '+starred().size+'　デッキ作成・対戦へ','open-decks home-decks',toBrowser));
 }
 if(!fresh&&!detail)return;
 const no=detail||state.cur.cards[state.idx].no;
 if(!state.own[no])return;
 const place=detail?view.querySelector('.dname'):view.querySelector('#go');
 const jump=button('デッキを作る ›','open-decks '+(detail?'detail-decks':'quick'),toBrowser);
 const star=button('','bookmark',()=>{
  const ids=starred();
  if(ids.has(no))ids.delete(no);else ids.add(no);
  persist(no);
  paint();
 });
 function paint(){
  const on=starred().has(no);
  star.setAttribute('aria-pressed',String(on));star.textContent=on?'★ 気になる':'☆ 気になる';
  jump.hidden=!on;
 }
 star.dataset.mark=no;star.repaint=paint;
 paint();
 if(detail)place.after(star,jump);
 else {
  place.before(star,jump);
  // 元のカード・「次へ」の位置は維持し、狭い画面でのみ星の余白を詰める。
  const gap=place.offsetTop-(surface.querySelector('#rvstage').offsetTop+surface.querySelector('#big').offsetTop+surface.querySelector('#big').offsetHeight);
  if(gap<60) {
   star.style.cssText='min-height:0;padding:0 8px;bottom:156px;height:'+Math.max(28,gap-7)+'px';
  }
 }
}
new MutationObserver(addControls).observe(view,{childList:true});
window.addEventListener('pageshow',e=>{if(e.persisted)render()});
addControls();

// 縦のドラッグをタップと誤判定させない。袋切りは元の横操作だけ。
let cutStart;
view.addEventListener('pointerdown',e=>{cutStart=e.target.closest('#cutwrap')?[e.clientX,e.clientY]:null},true);
view.addEventListener('pointerup',e=>{
 if(cutStart&&Math.abs(e.clientX-cutStart[0])<=8&&Math.abs(e.clientY-cutStart[1])>8)e.stopPropagation();
 cutStart=null;
},true);
