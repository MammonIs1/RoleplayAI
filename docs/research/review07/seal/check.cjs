'use strict';
// Adjacent local specimen only. Do not import the page's model or projection.
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const {join}=require('node:path');
const {chromium}=require('playwright-core');
const url=pathToFileURL(join(__dirname,'seal.html')).href;
const looks=['day','night','press'],modes=['event','person'];
const sizes=[[390,844,18],[320,568,24],[640,360,20],[912,760,18],[320,568,36,true]];
const rows=[],errors=[],count={pointer:0,dom:0,key:0,states:0,checks:0};
const orig='把信放在灯下。', edit='把信放在雨中。', signed='初八，他会回来。';
const exp={
 cover:['只见信封。','这是谁捎来的信？'],
 mark:['封口添了一道水痕，信还没拆。','慢些，别碰湿了的那道封口。'],
 open:['我初八归。','初八。我还能赶上渡船。'],
 meet:['我初八归。','我得在初八前赶到渡口。'],
 south:['我初八归。','初八那天，我多撑一趟。']
};
const hidden=/初八|归期|水痕|归帆|阿芜|青禾|拆读|等灯|递信|北渡|南市|重逢|信封|旧戏|旅客|渡工|灯下|封口|她早知道|天亮再走|纸上试句|拟给助手|初遇/;
let route='';
function measure(groups){
 const q=id=>document.getElementById(id), bad=[],m={},rect=e=>e.getBoundingClientRect();
 if(document.documentElement.scrollWidth>innerWidth+1)bad.push('horizontal');
 const ids=Array.from(document.querySelectorAll('[id]'),e=>e.id);
 if(new Set(ids).size!==ids.length)bad.push('duplicate ID');
 const controls=Array.from(document.querySelectorAll('textarea,button'));
 for(const [i,el] of controls.entries()){
  const r=rect(el);
  if(r.left< -1||r.right>innerWidth+1||r.width<47.99||r.height<47.99||el.scrollWidth>el.clientWidth+1)bad.push([el.id,r.width,r.height,r.left,r.right]);
  for(const b of controls.slice(i+1)){
   const o=rect(b);
   if(Math.min(r.right,o.right)-Math.max(r.left,o.left)>1&&Math.min(r.bottom,o.bottom)-Math.max(r.top,o.top)>1)bad.push([el.id,b.id]);
  }
 }
 const walker=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT),range=document.createRange();
 while(walker.nextNode()){
  const t=walker.currentNode;if(!t.nodeValue.trim()||t.parentElement.closest('script,style,textarea'))continue;
  range.selectNodeContents(t);
  for(const r of range.getClientRects())if(r.left< -1||r.right>innerWidth+1)bad.push([t.nodeValue.slice(0,16),r.left,r.right]);
 }
 for(const [name,keys] of Object.entries(groups)){
  const rs=keys.map(k=>{if(!q(k)?.getClientRects().length)throw Error('not visible: '+k);return rect(q(k));});
  const top=Math.min(...rs.map(r=>r.top+scrollY)),end=Math.max(...rs.map(r=>r.bottom+scrollY));
  m[name]=Math.max(0,Math.ceil((end-innerHeight-1)/(innerHeight/2)));
  m[name+'Fit']=+(top>=-1&&end<=innerHeight+1);
  m[name+'Span']=+(end-top<=innerHeight+1);
 }
 return {m,bad};
}
async function run(p,[width,height,font,forced],look,mode,layout){
 route=[width,height,font,look,mode].join('/');
 const row={route};
 const id=k=>p.locator('#'+k);
 async function click(...keys){for(const k of keys){await id(k).click();count.pointer++;}}
 async function go(...keys){await p.evaluate(list=>{for(const name of list){const e=document.getElementById(name);if(!e||e.disabled)throw Error('inactive '+name);e.click();}},keys);count.dom+=keys.length;}
 async function key(k){await p.keyboard.press(k);count.key++;}
 async function verify(want,groups={}){
  const got=await p.evaluate(keys=>Object.fromEntries(keys.map(k=>[k,document.getElementById(k)?.textContent??null])),Object.keys(want));
  for(const [k,value] of Object.entries(want)){
   if(value instanceof RegExp)assert.match(got[k]??'',value,route+': '+k+' = '+got[k]);
   else assert.equal(got[k],value,route+': '+k+' = '+got[k]);count.checks++;
  }
  const {bad,m}=await p.evaluate(measure,groups);
  assert.deepEqual(bad,[],route+': '+JSON.stringify(bad.slice(0,4)));Object.assign(row,m);count.states++;
 }
 async function selection(value,start,end,direction){
  const state=await id('draft').evaluate(e=>[e.value,e.selectionStart,e.selectionEnd,e.selectionDirection,e===document.activeElement]);
  assert.deepEqual(state,[value,start,end,direction,true],route);
 }
 async function projected(which,extra={},short=false){
  const [unit,line]=exp[which];
  await verify({eligible:'可用依据｜'+unit,offer:'拟给助手｜'+(short?'无 · 整条放不下':unit),sample:'纸上试句｜'+(short?'不试排。没有容得下的完整摘句。':line),...extra});
 }
 async function sealed(){
  await verify({old:null,apply:null,offer:null,draft:null,clue:null,meet:null,south:null,why:null,closed:/不可|收起/});
  const markup=await p.evaluate(()=>[document.querySelector('main').outerHTML,document.querySelector('footer').outerHTML,document.title].join(''));
  assert.doesNotMatch(markup,hidden);
  assert.doesNotMatch(await p.locator('body').ariaSnapshot(),hidden);
 }
 await p.goto(url);await p.evaluate(n=>document.documentElement.style.fontSize=n+'px',font);
 await go(look);
 await verify({old:signed,offer:null,apply:null,retired:null,why:null},{start:['old','event','person','draft']});
 await click(mode);
 await verify({focus:'北渡 · 初遇 · 等灯｜阿芜 · 旅客',played:'旧戏｜'+signed,why:/没有归期的依据.*未记/,offer:'拟给助手｜只见信封。',beat1:/水痕.*未拆/,who:/没拆.*未证/},
  {cause:['focus','played','why','clue'],when:['timeline'],who:['people'],both:['timeline','people'],try:['try'],line:['source','eligible','offer','sample','limits']});
 await click('try');
 await verify({scope:/北渡.*初遇.*旅客阿芜.*等灯起.*拆读前/,before:'现在拟给｜只见信封。',nowLine:'现在试句｜'+exp.cover[1],after:'改后拟给｜'+exp.mark[0],then:'改后试句｜'+exp.mark[1],except:/重逢.*南市.*不改/,warn:/仍撤回.*不能保证/},
  {decide:['decision','effects','cancel','apply']});
 rows.push(row);if(layout)return;
 await click('cancel');await selection(orig,4,6,'forward');
 await p.keyboard.insertText('雨中');await selection(edit,6,6,'forward');
 await id('draft').evaluate(e=>e.setSelectionRange(4,6,'backward'));
 await click(mode);await projected('cover',{try:'试留这道水痕',remove:null});
 await click('clue');await verify({signed:/阿芜.*北渡旅客/,played:signed,why:/另听过.*未记.*不能断定/,notes:/没告诉人物/,rule:/因「信」入选.*未记/,retired:/她早知道归期。此说已撤回。.*不作依据/,history:/不能保证/,name:/青禾.*没记署名/});
 await key('Escape');await click('try','apply');
 await projected('mark',{status:/已留/,try:null,remove:'试撤下水痕',played:'旧戏｜'+signed});
 await click('t0');await projected('cover',{try:null,remove:null,played:null,who:/递信/});
 await click('t1');await projected('mark',{who:/等灯/});
 await click('t2');await projected('open',{try:null,remove:null,who:/拆读.*已读/,source:/亲见信文/});
 await go('swap','t1','meet');await projected('meet',{identity:'阿芜 · 旅客',untouched:/不采用/,apply:null,try:null});
 await go('back','south');await projected('south',{identity:'阿芜 · 渡工',otherFact:/副本/,apply:null,try:null});
 await key('Escape');await projected('mark');await key('Escape');await selection(edit,4,6,'backward');
 await go('write0');await id('draft').fill('先写的一拍。');await go('write2');await id('draft').fill('后写的一拍。');
 await go(mode,'t0','writeHere');assert.equal(await id('draft').inputValue(),'先写的一拍。');
 await go('write2');assert.equal(await id('draft').inputValue(),'后写的一拍。');await go('write1');await selection(edit,4,6,'backward');
 await go(mode,'short');await projected('mark',{limits:/7 字/},true);
 await go('clue');await verify({retired:'从台词摘出｜篇幅不足，整条不列。 不作依据。'});
 await go('back','t2');await projected('open');await go('t1','short','remove');
 await verify({before:'现在拟给｜'+exp.mark[0],nowLine:'现在试句｜'+exp.mark[1],after:'改后拟给｜'+exp.cover[0],then:'改后试句｜'+exp.cover[1],warn:/仍撤回/});
 await key('Escape');await selection(edit,4,6,'backward');await go(mode);await projected('mark');
 await go('remove','apply');await projected('cover',{status:/仍撤回/});
 await go('try');const old=await id('apply').elementHandle();await go('revision');await old.evaluate(e=>e.click());
 await projected('cover',{status:/第 2 版.*作废/,apply:null});await go('try','apply');await projected('mark',{source:/第 2 版/});
 await go('revision');await projected('cover',{remove:null,apply:null});
 await go('try','apply','remove','lock');await sealed();await key('Escape');await sealed();
 await go('plain');await verify({question:'八点入场，几点开场？',answer:'只知道八点入场。几点开场，没给出。',apply:null,return:'回不可读页'});
 assert.doesNotMatch(await p.locator('body').ariaSnapshot(),hidden);await go('return');await sealed();
 await go('restore',mode);await projected('cover',{try:'试留这道水痕',apply:null,remove:null});await go('toDraft');await selection(edit,4,6,'backward');
 await go('write0',mode,'t1','south');await verify({plain:'结束查阅，试普通问答'});
 await go('plain');await verify({return:'回原稿',offer:null,otherFact:null});await key('Escape');
 assert.equal(await id('draft').inputValue(),'先写的一拍。');
 await go(mode,'t1','try');await verify({plain:'取消预览，试普通问答'});
 await go('plain','return');assert.equal(await id('draft').inputValue(),'先写的一拍。');
 await go(mode,'t1');await projected('cover',{apply:null,remove:null});
}
async function main(){
 const layout=process.argv.includes('--layout');
 const browser=await chromium.launch({executablePath:process.env.CHROME_BIN,args:['--disable-gpu','--no-sandbox']});
 try{
  for(const size of sizes){
   const [width,height,,forced]=size;
   const page=await browser.newPage({viewport:{width,height},deviceScaleFactor:2,reducedMotion:'reduce',forcedColors:forced?'active':'none',offline:true});
   page.setDefaultTimeout(5000);page.on('request',r=>{if(r.url()!==url)errors.push('external');});
   page.on('pageerror',e=>errors.push(e.message));page.on('console',m=>{if(m.type()==='error')errors.push(m.text().slice(0,100));});
   for(const look of looks)for(const mode of modes)await run(page,size,look,mode,layout);
   await page.close();
  }
  assert.deepEqual(errors,[]);console.log(JSON.stringify({rows,count,errors},null,1));
 }finally{await browser.close();}
}
main().catch(e=>{console.error(route,errors,e);process.exitCode=1;});
