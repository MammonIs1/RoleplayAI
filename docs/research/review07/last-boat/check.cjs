'use strict';
// For this trusted, local fixture only. Read real function executions separately from the DOM.
const {chromium}=require('playwright-core');
const assert=require('node:assert/strict'),path=require('node:path'),fs=require('node:fs');
const {pathToFileURL}=require('node:url');
const url=pathToFileURL(path.join(__dirname,'last-boat.html')).href;
const material=fs.readFileSync(path.join(__dirname,'brief.md'),'utf8');
const subject='今晚去灯岛，末班船几点？',address='鹭津渡务 · 北埠';
const expected=[address,{question:subject,date:'6 月 18 日',from:'北埠',to:'灯岛'}];
const complete='今晚 21:40 这班停开。20:10 仍开，是末班。';
const other='今晚 21:40 仍开，是末班。';
for(const s of [subject,address,complete,other,'没见回音','只到半句','附错牌'])assert(material.includes(s));
const styles=['day','night','press'],windows=[[390,844,18],[320,568,24],[640,360,20],[912,760,18]];
const scenarios=['none','silent','cut','match','other'];
const statuses=['没去问','未见回音','只有半句','答与北埠牌相符','答附北浦牌，站不对','旧答与北浦牌相符'];
const judgments=['没有交出，也没有答复。不会留待下次执行。','没有可读答复。对方是否处理、结果如何，都不清楚。','后文不明。21:40 开还是停、是不是末班，都不能确定。','北埠牌与答复相符。21:40 停开，末班是 20:10。','答称末班 20:10。附的是北浦牌，缺北埠牌，不能核定北埠末班。','北浦牌与旧答相符。21:40 仍开，是末班。'];
const drafts=[['',0,0,'forward'],['到岸以后，在旧桥边等我。',5,5,'forward'],['到岸以后，在旧桥边等我。',6,8,'backward']];
const rows=[],edges=[],errors=[];let step,here,checks=0,loads=0,taps=0,selects=0;
const smoke=process.argv.includes('--smoke');

// The page has no test counter. Capture the arguments at invocation before forwarding to
// the unmodified function, and independently check executed function ranges via V8 below.
function witness(){
 const entries=[];let wrapped;
 Object.defineProperty(window,'observed',{get:()=>structuredClone(entries)});
 Object.defineProperty(window,'pierOffice',{
  get:()=>wrapped,
  set:fn=>{wrapped=function(...args){
   entries.push(structuredClone(args));
   if(window.reenterOnce){
    window.reenterOnce=false;
    document.getElementById('give').dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true}));
    window.reentered=true;
   }
   return Reflect.apply(fn,this,args);
  }}
 });
}
function inspect(){
 const $=id=>document.getElementById(id),box=e=>e.getBoundingClientRect(),b=id=>box($(id)),v=b('page');
 const bad=[],ids=new Set(),all=[...document.querySelectorAll('button,select,textarea')];
 for(const e of document.querySelectorAll('[id]')){if(ids.has(e.id))bad.push('duplicate '+e.id);ids.add(e.id)}
 if(v.top<b('strip').bottom-.5||v.height<160||v.bottom>innerHeight+.5)bad.push('viewport');
 for(const el of document.querySelectorAll('#page,#strip,#leaf,.short,.records,.tail,.cover,.dock,.board,.ledger,.actions,.line,.entry,.arrival')){
  if(el.scrollWidth>el.clientWidth+1)bad.push([el.id||el.className,el.scrollWidth,el.clientWidth]);
 }
 for(const [i,e] of all.entries()){
  const r=box(e);if(r.width<47.95||r.height<47.95||r.x<-.5||r.right>innerWidth+.5)bad.push([e.id,r.x,r.width,r.height]);
  for(const f of all.slice(i+1)){
   if(e.closest('#strip')!==f.closest('#strip'))continue;
   const t=box(f);if(Math.min(r.bottom,t.bottom)-Math.max(r.top,t.top)>.25&&Math.min(r.right,t.right)-Math.max(r.left,t.left)>.25)bad.push(e.id+'/'+f.id);
  }
 }
 const nodes=document.createTreeWalker($('leaf'),NodeFilter.SHOW_TEXT),range=document.createRange();
 while(nodes.nextNode()){
  const n=nodes.currentNode;if(!n.nodeValue.trim()||n.parentElement.closest('select,textarea'))continue;
  range.selectNodeContents(n);for(const r of range.getClientRects())if(r.x<-1||r.right>innerWidth+1)bad.push(n.nodeValue.slice(0,22));
 }
 const fits=(...keys)=>keys.every(k=>b(k).top>=v.top-.5&&b(k).bottom<=v.bottom+.5);
 const bottom=(...keys)=>Math.round(Math.max(...keys.map(k=>b(k).bottom))-v.bottom);
 const out={};
 if($('directory'))Object.assign(out,{first:fits('focus','open-li'),both:fits('focus','open-li','open-yu'),over:bottom('open-yu')});
 if($('advice')){
  const minimum=['who','fact','advice'],full=[...minimum,'reply','original',...($('board')?['board']:[])];
  Object.assign(out,{reader:v.height,minimum:fits(...minimum),withReply:fits(...minimum,'reply'),full:fits(...full),minimumOver:bottom(...minimum),fullOver:bottom(...full),action:fits(...full,'at','compare')});
 }
 if($('check'))out.contrast= fits('check');
 if($('scope'))out.permission=fits('scope','limits','fake','give','decline');
 return {bad,out};
}
async function run(p,cdp,win,style,story,i){
 const [width,height,size]=win,offset=(windows.indexOf(win)+styles.indexOf(style)+i)%3;
 const [text,start,end,dir]=drafts[offset],before=[text,start,end,dir];
 const route=(windows.indexOf(win)+styles.indexOf(style)+i)%2?['talk','mail']:['mail','talk'];
 here=[style,width,story].join('/');const base=taps;
 const result={here,route:route.join('/'),input:['empty','caret','backward'][offset]};
 const q=id=>p.locator('#'+id);
 const tap=async id=>{step=id;await q(id).click();taps++};
 const pick=async(id,value)=>{step=id;await q(id).selectOption(String(value));selects++};
 const read=async(id,...texts)=>{const s=await q(id).textContent();for(const t of texts)assert(s.includes(t),`${id}: ${s} lacks ${t}`)};
 const check=async()=>{const {bad,out}=await p.evaluate(inspect);assert.deepEqual(bad,[]);checks++;return out};
 const observed=async sent=>assert.deepEqual(await p.evaluate(()=>window.observed),sent?[expected]:[]);
 const input=async()=>q('draft').evaluate(d=>[d.value,d.selectionStart,d.selectionEnd,d.selectionDirection]);
 const set=async(id,values)=>q(id).evaluate((d,[v,s,e,dr])=>{d.focus();d.value=v;d.setSelectionRange(s,e,dr)},values);
 const focus=async id=>assert.equal(await p.evaluate(()=>document.activeElement.id),id);
 const verify=async(key,from)=>{
  const n=key==='yu'?5:i,name=n===5?'送阿榆':'接阿黎',station=n===5?'北浦':'北埠';
  await read('who',name,'6 月 18 日',n===5?'15:50':'16:05',station,'灯岛',from==='talk'?'原问':'查问记录');
  await read('original',name,subject);await read('advice',statuses[n],judgments[n],'「今晚」指 18 日','6 月 19 日未查');
  await read('fact',n===5?'旧件':n===0?'本页没有尝试':'本页试过一次','鹭津渡务 · '+station);
  assert.equal(await q('draft').count(),from==='talk'?1:0);
  if(n<2){assert.equal(await q('words').count(),0);await read('reply',n?'没有可读答复':'没去问，没有答复')}
  else assert.equal(await q('words').textContent(),n===5?other:n===2?'今晚 21:40':complete);
  if(n<3){assert.equal(await q('board').count(),0);assert(!(await q('leaf').textContent()).includes('20:10'))}
  else {
   await read('board','本件附牌','6 月 18 日',n===3?'北埠 → 灯岛':'北浦 → 灯岛');
   assert.deepEqual(await p.locator('.sailing').allTextContents(),n===3?['20:10开 · 末班','21:40停开']:['21:40开 · 末班']);
   if(n===4)await read('board','非北埠');
  }
  assert.equal(await p.locator('#give,#decline,#review,form').count(),0);
 };
 await p.setViewportSize({width,height});await p.goto(url);await cdp.send('Profiler.takePreciseCoverage');
 await pick('size',size);await pick('look',style);await pick('story',story==='none'?'match':story);
 await set('draft',before);const orig=await input();assert.deepEqual(orig.slice(0,3),before.slice(0,3));if(end>start)assert.equal(orig[3],'backward');
 await check();await tap('review');await read('scope',subject,address,'6 月 18 日','北埠 → 灯岛');
 await p.evaluate(()=>window.stale=document.getElementById('give'));await tap('revise');await p.evaluate(()=>window.stale.click());
 assert.deepEqual(await input(),orig);await tap('review');await observed(false);result.permission=(await check()).permission;
 await p.evaluate(()=>window.stale=document.getElementById('give'));
 await tap(i?'give':'decline');await p.evaluate(()=>{window.stale.click();window.stale.click()});
 await read('stub',i?'已试一次':'没有去问',i?'不能撤回':'没有排队');await observed(i>0);
 assert.deepEqual(await input(),orig);await check();await tap('away');await check();
 let firstValue=orig,oldValue=['我在岸边等你。',1,4,'backward'];
 for(const [round,from] of route.entries()){
  await tap('return');await read('focus','6 月 19 日 09:10');await check();await tap(from);
  await read('open-li','接阿黎','16:05',address,statuses[i]);await read('open-yu','送阿榆','15:50','鹭津渡务 · 北浦',statuses[5]);
  const dir=await check();await tap('open-li');await focus('focus');await verify('li',from);
  const detail=await check();result[from]={dir,detail};
  if(width===320){const snapshot=await q('leaf').ariaSnapshot();for(const s of ['接阿黎',address,judgments[i],'6 月 19 日未查'])assert(snapshot.includes(s));if(i===4)assert(snapshot.includes('非北埠'))}
  await tap('compare');await read('check','6 月 18 日','北埠',i===4?'北浦':i<3?'本件没有船牌':'20:10');
  await read('passage',i?'试问':'原问','6 月 18 日','北埠','灯岛');if(i)await read('passage',subject);
  result[from].contrast=(await check()).contrast;
  if(!round){
   await pick('look',styles[(styles.indexOf(style)+1)%3]);await verify('li',from);await read('check','北埠');await pick('look',style);
  }
  await tap('fold');await tap('put');await read('leaf',i?'不能撤回':'没有待办');await tap('undo');await verify('li',from);
  if(from==='talk'){await tap('write');await focus('draft');assert.deepEqual(await input(),firstValue)}
  await tap('at');await focus('original');await read('focus','接阿黎');await read('original',subject);await check();
  await tap('write');await focus('draft');assert.deepEqual(await input(),firstValue);
  if(round){
   await p.keyboard.insertText('岸');assert.equal((await input())[0],text.slice(0,start)+'岸'+text.slice(end));firstValue=await input();
  }
  await tap('list');await focus('open-li');await tap('open-yu');await verify('yu',from);await check();
  await tap('at');await focus('original');await read('focus','送阿榆');await tap('write');
  if(!round){assert.equal((await input())[0],oldValue[0]);await set('draft',oldValue)}
  assert.deepEqual(await input(),oldValue);await tap('read');await verify('yu',from);await tap('list');await focus('open-yu');
  await tap('across');await read('open-li',statuses[i]);await tap('across');await tap('open-li');await verify('li',from);
  await tap('at');assert.deepEqual(await input(),firstValue);await observed(i>0);await tap('away');
 }
 const raw=await cdp.send('Profiler.takePreciseCoverage');
 const invocations=raw.result.filter(script=>script.url===url).flatMap(script=>script.functions.filter(f=>f.functionName==='enquire').map(f=>f.ranges[0].count));
 assert.equal(invocations.reduce((a,b)=>a+b,0),i?1:0);await observed(i>0);
 result.v8=invocations;result.entries=await p.evaluate(()=>window.observed);result.taps=taps-base;rows.push(result);
}
async function edge(p,cdp,style,route){
 here=`${style}/${route}/reenter`;
 const k=async id=>{step=id;await p.locator('#'+id).focus();await p.keyboard.press('Enter')};
 const layout=async()=>{const {bad,out}=await p.evaluate(inspect);assert.deepEqual(bad,[]);return out};
 await p.setViewportSize({width:320,height:568});await p.emulateMedia({forcedColors:'active'});await p.goto(url);
 await cdp.send('Profiler.takePreciseCoverage');await p.selectOption('#size','24');await p.selectOption('#look',style);await p.selectOption('#story','other');
 await k('review');await layout();await p.evaluate(()=>{
  window.reenterOnce=true;window.inPlace=0;
  document.addEventListener('click',e=>{if(e.target.id==='give'&&e.target.isConnected)window.inPlace++},true);
 });await k('give');
 assert.deepEqual(await p.evaluate(()=>[window.reentered,window.inPlace]),[true,2]);
 await k('away');await k('return');await k(route);await layout();
 const index=await p.locator('#directory').ariaSnapshot();assert(index.includes('埠头的埠')&&index.includes('三点水的浦'));
 await k('open-li');await layout();await k('compare');await layout();
 await p.setViewportSize({width:640,height:360});await layout();await k('fold');await k('at');
 await k('write');await p.keyboard.insertText('我想问的是 19 日。');await k('read');await k('put');await k('home');
 await k(route==='mail'?'talk':'mail');await k('open-li');await k('at');await k('write');
 assert.equal(await p.inputValue('#draft'),'我想问的是 19 日。');
 assert.deepEqual(await p.evaluate(()=>window.observed),[expected]);
 const {result}=await cdp.send('Profiler.takePreciseCoverage');
 const count=result.filter(s=>s.url===url).flatMap(s=>s.functions.filter(f=>f.functionName==='enquire').map(f=>f.ranges[0].count));
 assert.deepEqual(count,[1]);edges.push({here,count,clicks:await p.evaluate(()=>window.inPlace)});
}
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME_BIN,args:['--disable-gpu','--disable-background-networking']});
 try{
  const p=await b.newPage({offline:true,reducedMotion:'reduce',serviceWorkers:'block'});p.setDefaultTimeout(4000);
  p.on('request',r=>r.url()===url?loads++:errors.push('outside request'));p.on('pageerror',e=>errors.push(String(e)));
  await p.route('**/*',r=>r.request().url()===url?r.continue():r.abort());await p.addInitScript(witness);
  const cdp=await p.context().newCDPSession(p);await cdp.send('Profiler.enable');await cdp.send('Profiler.startPreciseCoverage',{callCount:true,detailed:false});
  for(const w of smoke?[windows[1]]:windows)for(const a of smoke?['night']:styles)for(const [i,s] of scenarios.entries())await run(p,cdp,w,a,s,i);
  assert.equal(loads,smoke?5:60);assert.equal(new Set(rows.map(r=>r.here)).size,loads);
  for(const a of smoke?['night']:styles)for(const route of ['talk','mail'])await edge(p,cdp,a,route);
  await cdp.send('Profiler.stopPreciseCoverage');assert.deepEqual(errors,[]);assert.equal(loads,smoke?7:66);
  console.log(JSON.stringify({browser:b.version(),loads,checks,taps,selects,errors,rows,edges}));
 }finally{await b.close()}
})().catch(e=>{console.error('FAIL',here,step,errors,e);process.exitCode=1});
