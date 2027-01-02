'use strict';
// Run against the adjacent local document. The expectation table does not import its data.
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const {join}=require('node:path');
const {chromium}=require('playwright-core');
const uri=pathToFileURL(join(__dirname,'kite.html')).href;
const views=[[390,844,18],[320,568,24],[640,360,20],[912,760,18],[320,568,36,true]];
const looks=['day','night','press'];
const copy={3:'20:40 开演',4:'开演时间请见现场通知',5:'20:40 开演'};
const labels={3:'第三版',4:'第四版',5:'第五版'};
const orig='灯光单还要再核吗？',words='  灯光单还要再核吗？\n北站纸鸢 <b>20:40 开演</b>  ',later=words+'\n　这句话我没发。';
const next='下一问 · 南站纸鸢 · 温度 0.7';
const limit='只拟校对这一行。不带入场行、旧话、草稿或额外提示；不拟标题或提取，不转备用。';
const past={past:'第二版 · 北站校过 20:30 开演',unknown:'当时标题、提取去向未知。'};
const count={loads:0,pointer:0,key:0,dom:0,forms:0,states:0,layouts:0},rows=[],sweeps=[],errors=[];
let route='';
function geometry(groups){
 const $=id=>document.getElementById(id),rect=e=>e.getBoundingClientRect(),bad=[],stats={};
 if(document.documentElement.scrollWidth>innerWidth+1)bad.push('overflow');
 const controls=[...document.querySelectorAll('button,textarea')].filter(e=>e.getClientRects().length);
 for(const e of controls){
  const r=rect(e);
  if(r.left< -1||r.right>innerWidth+1||r.height<47.99||r.width<47.99||e.scrollWidth>e.clientWidth+1)bad.push([e.id,r.left,r.right,r.width,r.height]);
  for(const b of controls.slice(controls.indexOf(e)+1)){
   const o=rect(b);
   if(Math.min(r.right,o.right)-Math.max(r.left,o.left)>1&&Math.min(r.bottom,o.bottom)-Math.max(r.top,o.top)>1)bad.push([e.id,b.id]);
  }
 }
 const walk=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT),range=document.createRange();
 while(walk.nextNode()){
  const n=walk.currentNode;if(!n.nodeValue.trim()||n.parentElement.closest('script,style,textarea'))continue;
  range.selectNodeContents(n);
  for(const r of range.getClientRects())if(r.left< -1||r.right>innerWidth+1)bad.push([n.nodeValue.slice(0,18),r.left,r.right]);
 }
 const all=[...document.querySelectorAll('[id]')].map(e=>e.id);
 if(new Set(all).size!==all.length)bad.push('duplicate ID');
 for(const [name,ids] of Object.entries(groups)){
  const boxes=ids.map(id=>{const e=$(id);if(!e?.getClientRects().length)throw Error('missing '+id);return rect(e);});
  const bottom=Math.max(...boxes.map(r=>r.bottom)),top=Math.min(...boxes.map(r=>r.top));
  stats[name]=Math.max(0,Math.ceil((bottom-innerHeight-1)/(innerHeight/2)));
  stats[name+'Fit']=Number(top>=-1&&bottom<=innerHeight+1);
 }
 return {stats,bad};
}
// Different traces begin with a fresh page. Detached controls must not commit newer content.
function permutations({mode,phase,change}){
 const by=id=>document.getElementById(id);
 const test=(ok,what)=>{if(!ok)throw Error([mode,phase,change,what].join('/'));};
 let activations=0;
 const doIt=(...ids)=>{for(const id of ids){const e=by(id);test(e&&!e.disabled,'no '+id);e.click();activations++;}};
 const pageText=id=>by(id)?.textContent??'';
 const absent=(...ids)=>ids.every(id=>!by(id));
 doIt(mode,'N','low');
 if(phase!=='select')doIt('check');
 if(phase==='kept')doIt('keep');
 const before=by('check')||by('keep')||by('finish');test(before,'start');
 if(change.includes('off')){
  doIt('settings','toggle','back');test(absent('restart','check','keep','finish')&&sheet===null&&pageText('why').includes('已停用'),'off');
  doIt('settings','toggle','back');test(pageText('why').includes('又启用'),'on');
 }
 if(change.includes('edit')){
  doIt('edit');test(absent('check','keep','finish')&&sheet===null&&pageText('now').includes('开演时间请见现场通知'),'edit');
  if(change.includes('same')){doIt('edit');test(pageText('why').includes('同文')&&pageText('now').includes('第五版'),'same');}
 }
 before.click();
 test(absent('check','keep','finish')&&sheet===null&&pageText('was').includes('第三版')&&pageText('was').includes('北站纸鸢'),'revived');
 doIt('night','historyTool','back','restart');
 test(absent('check','keep','finish')&&by('N').getAttribute('aria-pressed')==='false'&&by('usual').getAttribute('aria-pressed')==='true','reuse');
 doIt('N','check','keep');before.click();
 test(by('finish')&&!!sheet,'old control');
 const output={proof:sheet,label:pageText('version'),line:pageText('quote')};
 const finish=by('finish');doIt('finish');finish.click();
 test(sheet===null&&absent('keep','finish')&&document.activeElement.id==='draft','not cleared');
 return {...output,text:by('draft').value,activations};
}
async function run(browser,[width,height,font,forced=false],look,mode){
 route=[width,height,font,look,mode].join('/');
 const c=await browser.newContext({viewport:{width,height},offline:true,deviceScaleFactor:2,
  forcedColors:forced?'active':'none',reducedMotion:'reduce'});
 const page=await c.newPage();page.setDefaultTimeout(5000);
 page.on('request',r=>{if(r.url()!==uri)errors.push([route,'external']);});
 page.on('console',m=>{if(m.type()==='error')errors.push([route,m.text().slice(0,110)]);});
 page.on('pageerror',e=>errors.push([route,e.message]));
 const loc=id=>page.locator('#'+id);
 async function touch(...ids){for(const id of ids){await loc(id).click();count.pointer++;}}
 async function go(...ids){await page.evaluate(ids=>{for(const id of ids){const b=document.getElementById(id);if(!b||b.disabled)throw Error('cannot activate '+id);b.click();}},ids);count.dom+=ids.length;}
 async function key(k){await page.keyboard.press(k);count.key++;}
 async function fill(s){await loc('draft').fill(s);count.forms++;}
 async function expect(obj,text=words,focus){
  const got=await page.evaluate(ids=>{
   const get=id=>document.getElementById(id);
   return [Object.fromEntries(ids.map(id=>[id,get(id)?.textContent??null])),get('draft').value,get('draftLabel').textContent,document.activeElement.id];
  },Object.keys(obj));
  assert.deepEqual(got.slice(0,3),[obj,text,next],route+' '+JSON.stringify(got));if(focus)assert.equal(got[3],focus);count.states++;
 }
 async function measure(groups={}){
  await page.evaluate(()=>scrollTo(0,0));
  const {stats,bad}=await page.evaluate(geometry,groups);count.layouts++;assert.deepEqual(bad,[],route+' '+JSON.stringify(bad));return stats;
 }
 async function verify(kept,t=0.2,ver=3,ep=1,draft=words){
  await expect({version:'北岸海报 · '+labels[ver],quote:copy[ver],target:`北站纸鸢 · 温度 ${t}`,limits:limit,
   later:next+'。会话未改。',status:kept?'暂留这一次 · 未发':'只预看 · 未发',
   keep:kept?null:'留在输入处',finish:kept?'演练用完 · 不发送':null},draft);
  assert.deepEqual(await page.evaluate(()=>[sheet,Object.isFrozen(sheet)]),[
   {edition:ver,stationRevision:ep,recipient:'N',purpose:'校对',temperature:t,line:copy[ver]},true]);
  assert.equal(await loc('draft').isVisible(),kept);
  assert(!/灯光单|20:00|20:30|这句话我没发/.test(await loc('plan').innerText()));
 }
 async function load(){
  await page.goto(uri);count.loads++;
  const media=await page.evaluate(n=>{document.documentElement.style.fontSize=n+'px';return [matchMedia('(forced-colors:active)').matches,matchMedia('(prefers-reduced-motion:reduce)').matches];},font);
  assert.deepEqual(media,[forced,true]);await go(look);
 }
 await load();await expect({headline:copy[3],...past},orig);await fill(words);
 await loc('draft').evaluate(e=>e.setSelectionRange(2,7,'backward'));
 const start=await measure({entry:['headline',mode]});
 const clicks=count.pointer;
 await touch(mode);await expect({edition:'北岸海报 · 第三版'+(mode==='station'?' · 仅此行':''),current:copy[3],check:null,only:limit,...past});
 const first=await measure({source:['edition','current'],past:['past','unknown','history'],
  both:['edition','current','past','unknown','history'],sites:['N','S']});
 await touch('N','low');
 await expect(mode==='line'?{inline:'拟给北站纸鸢 · 温度 0.2'}:{forN:'本次拟校 · 温度 0.2',forS:'本次未选',receiver:'反查 · 北站纸鸢拟见'});
 const dial=await measure({tune:['N','S','low','usual',mode==='line'?'inline':'forN','current','check']});
 await touch('check');await verify(false);
 const toCheck=count.pointer-clicks;
 const decision=await measure({core:['plan','later'],decide:['plan','later','adjust','keep','cancel']});
 const oldBox=await loc('keep').evaluate(e=>{const r=e.getBoundingClientRect();return [r.left+r.width/2,r.top+r.height/2];});
 await loc('keep').evaluate(e=>e.addEventListener('pointerdown',event=>{window.lastKeep=[event.clientX,event.clientY];},{once:true}));
 await touch('keep');await verify(true);
 const retain=count.pointer-clicks;
 const back=await measure({read:['plan','later','draftLabel','draft'],act:['plan','later','cancel','finish']});
 back.hit=await page.evaluate(([x,y])=>Number(document.elementFromPoint(x,y)?.id==='finish'),oldBox);
 back.nextAction=await page.evaluate(()=>Number(Boolean(document.elementFromPoint(...window.lastKeep)?.closest('button'))));
 assert.equal(back.hit+back.nextAction,0,route+' hold and consume overlap');
 await go('settings');await expect({default:'会话照常用南站纸鸢 · 温度 0.7',availability:'北站 · 纸鸢 · 启用',finish:null});await measure();
 await key('Escape');await verify(true);
 await go('historyTool');await expect({answer:'20:30，和给我的那行相同。',pastLimit:'南站没拿过这一行。标题、提取的去向未知。',finish:null});await measure();
 await key('Escape');await expect({},words,'historyTool');await verify(true);
 await touch('cancel');await expect({plan:null,finish:null},words,'draft');
 assert.deepEqual(await loc('draft').evaluate(e=>[e.selectionStart,e.selectionEnd,e.selectionDirection]),[2,7,'backward']);
 assert.equal(await page.evaluate(()=>sheet),null);
 await go(mode,'S','low');await expect({check:null,contrast:'这是南站，不是同名的北站。仅供对照，不留作本次。'});await measure();
 await go('N','usual','history','back');await expect({},words,'history');await go('check');await verify(false,0.7);
 await key('Escape');await expect({keep:null},words,'check');
 await go('S');await expect({check:null,keep:null});await go('N','low','swap',looks[(looks.indexOf(look)+1)%3],'check');await verify(false);
 await go('keep','revise','usual','check','keep');await verify(true,0.7);await fill(later);
 await go('settings','back');await verify(true,0.7,3,1,later);
 await touch('finish');await expect({plan:null,finish:null,notice:'演练结束，单次选择已移除。没有发送，也没有新答。'},later,'draft');
 await go(look,mode,'settings','toggle','back');await expect({check:null,keep:null},later);
 assert(await loc('N').isDisabled());await measure();
 await go('settings','toggle','back','N','low','check','edit');
 await expect({why:'海报已换版。未发送。',keep:null,finish:null},later);await measure();
 await go('restart','N','check');await verify(false,0.7,4,3,later);await measure();
 await go('keep','edit');await expect({why:'海报已换版。未发送。',keep:null,finish:null},later);await measure();
 await go('restart','N','low','check','keep','settings','toggle','back');await expect({why:'北站已停用。未发送。',restart:null,finish:null},later);await measure();
 await go('settings','toggle','back');await expect({why:'北站停用后又启用。未发送。',finish:null},later);
 await go('restart','N','low','check','keep');await verify(true,0.2,5,5,later);
 await go('cancel',mode,'N');await key('Escape');await expect({check:null,finish:null},later,'draft');
 if(width===390){
  for(const phase of ['select','check','kept'])for(const change of ['edit','edit-same','off','off-edit-same']){
   await load();await fill(words);
   const result=await page.evaluate(permutations,{mode,phase,change});
   const v=change==='edit'?4:change==='off'?3:5;
   assert.deepEqual(result.proof,{edition:v,stationRevision:change.startsWith('off')?3:1,recipient:'N',purpose:'校对',temperature:0.7,line:copy[v]});
   assert.equal(result.text,words);assert.equal(result.label,'北岸海报 · '+labels[v]);assert.equal(result.line,copy[v]);
   sweeps.push({route,phase,change,activations:result.activations});
  }
 }
 const row={route,mode,forced,...start,...first,...dial,toCheck,retain,...decision,...back};
 console.log(JSON.stringify(row));rows.push(row);await c.close();
}
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROME_BIN,args:['--no-sandbox','--disable-gpu','--disable-background-networking']});
 try{
  console.log(process.version,require('playwright-core/package.json').version,browser.version());
  for(const view of views)for(const look of looks)for(const mode of ['line','station'])await run(browser,view,look,mode);
  assert.deepEqual(errors,[]);assert.equal(sweeps.length,72);
  for(const forced of [false,true])for(const mode of ['line','station']){
   const a=rows.filter(r=>r.mode===mode&&r.forced===forced),totals={};
   for(const k of Object.keys(a[0]))if(typeof a[0][k]==='number')totals[k]=a.reduce((s,r)=>s+r[k],0);
   console.log(JSON.stringify({forced,mode,n:a.length,totals}));
  }
  console.log(JSON.stringify({count,sweeps:sweeps.length,extra:sweeps.reduce((s,t)=>s+t.activations,0),errors}));
 }finally{await browser.close();}
})().catch(e=>{console.error(route,e);process.exitCode=1;});
