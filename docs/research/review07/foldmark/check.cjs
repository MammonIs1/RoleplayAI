'use strict';
// Local, trusted fixture only. Discovery gets visible button text, not keys or a goal row.
const {chromium}=require('playwright-core'),assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url'),path=require('node:path');
const url=pathToFileURL(path.join(__dirname,'foldmark.html')).href;
const styles=['day','night','press'],sizes=[[390,844,18],[320,568,24],[640,360,20],[912,760,18]];
const names=['读书夜','观星夜'],smoke=process.argv.includes('--smoke');
const out={rows:[],edges:[],pointers:[],errors:[],checks:0,loads:0},cold=new Map();
let p,here,step,taps=0;
const text=()=>p.locator('main').innerText();
const input=()=>p.locator('#pen').evaluate(f=>[f.value,f.selectionStart,f.selectionEnd,f.selectionDirection]);
const selector=(a,b,dir)=>p.locator('#pen').evaluate((f,v)=>{f.focus();f.setSelectionRange(...v)},[a,b,dir]);
const listText=()=>p.locator('#index button').allInnerTexts();
function inspect(){
 const main=document.querySelector('main'),box=el=>el.getBoundingClientRect(),r=box(main),bad=[];
 const full=el=>box(el).top>=r.top-.5&&box(el).bottom<=r.bottom+.5;
 if(main.scrollWidth>main.clientWidth+1||document.documentElement.scrollWidth>innerWidth+1)bad.push('overflow');
 const controls=Array.from(document.querySelectorAll('button,input,textarea,select,summary')).filter(el=>el.getClientRects().length);
 for(const [i,el] of controls.entries()){
  const b=box(el);if(b.width<47.99||b.height<47.99||b.left<-.5||b.right>innerWidth+.5)bad.push(['bounds',el.id,b.toJSON()]);
  for(const other of controls.slice(i+1)){
   if(main.contains(el)!==main.contains(other))continue; // the scrolling content is clipped below the header
   const c=box(other);if(Math.min(c.right,b.right)-Math.max(c.left,b.left)>.5&&Math.min(c.bottom,b.bottom)-Math.max(c.top,b.top)>.5)bad.push(['overlap',el.id,other.id]);
  }
 }
 const exists=s=>document.querySelector(s),see=s=>!!exists(s)&&full(exists(s));
 return {bad,quick:see('#quick'),doors:see('#talk')&&see('#work'),finder:see('#find')&&see('#term'),slip:see('.slip'),
  first:see('#index button.held'),full:see('.headline')&&see('.piece'),start:main.scrollTop};
}
async function check(){out.checks++;const {bad,...rest}=await p.evaluate(inspect);assert.deepEqual(bad,[]);return rest}
// Operation by label only. Select one of several links only when they have identical wording.
async function press(...parts){
 step=parts.join('/');taps++;
 return p.evaluate(parts=>{
  const clean=s=>s.replace(/\s/g,'');
  const hits=[...document.querySelectorAll('button')].filter(el=>el.getClientRects().length&&parts.every(s=>clean(el.innerText).includes(clean(s))));
  if(!hits.length||new Set(hits.map(x=>x.innerText)).size!==1)throw Error(`ambiguous or missing ${parts}: ${hits.map(x=>x.innerText)}`);
  const btn=hits[0],main=document.querySelector('main'),m=main.getBoundingClientRect(),r=btn.getBoundingClientRect();
  const before=main.scrollTop,seen=r.top>=m.top-.5&&r.bottom<=m.bottom+.5;
  btn.scrollIntoView({block:'nearest'});btn.focus({preventScroll:true});const top=main.scrollTop;
  const result={seen,scroll:Math.abs(top-before),top};btn.click();return result;
 },parts);
}
async function start(look,[width,height,font],contrast=false){
 await p.setViewportSize({width,height});await p.emulateMedia({forcedColors:contrast?'active':'none'});await p.goto(url);
 await p.selectOption('#look',look);await p.selectOption('#size',String(font));return check();
}
// Scan the displayed list all the way down, in half-window steps. No target or metadata.
function scan(phrase){
 const main=document.querySelector('main'),m=main.getBoundingClientRect(),stride=Math.floor(m.height/2);
 const seen=new Set(),matches=[],before=main.scrollTop;let moves=0;
 if(before)throw Error('not at list start');
 for(;;){
  for(const el of main.querySelectorAll('button')){
   const r=el.getBoundingClientRect();if(seen.has(el)||!r.height||r.top<m.top-.5||r.bottom>m.bottom+.5)continue;
   seen.add(el);if(el.innerText.includes(phrase))matches.push({text:el.innerText,move:moves});
  }
  const at=main.scrollTop;main.scrollTop+=stride;if(main.scrollTop===at)break;moves++;
 }
 return {matches,moves,distance:main.scrollTop-before};
}
// The follow-up is a separate input. Rank only the visible candidates by shared adjacent pairs.
function clarify(matches,question){
 const pairs=Array.from(new Set([...question].slice(1).map((c,i)=>question[i]+c)));
 const scores=matches.map(x=>pairs.filter(w=>x.text.includes(w)).length);
 const leaders=matches.filter((_,i)=>scores[i]===Math.max(...scores));
 return {choice:leaders.length===1&&Math.max(...scores)>0?leaders[0].text:null,scores};
}
async function explore(phrase,door){
 const base=taps;
 if(door==='查字'){
  const field=p.getByRole('textbox',{name:'查可读原话、稿和来信'});await field.click();taps++;await field.fill(phrase);
 }
 const open=await press(door);await check();
 const {matches,...walk}=await p.evaluate(scan,phrase);
 return {open,matches,walk,toList:taps-base};
}
function evaluateCandidates(matches,topic,door){
 const P=topic+'入场',body=P+'。席位待定。开场待定。';
 const answer=topic==='读书夜'?'20:30 开场。':'20:20 停止入场。';
 const expected=[['周五《小报》第八稿','排期、校阅共用一份',body],['周六','票面',P+'。请带纸票。'],
  ['周六《小报》第八稿','排期',body],['周五《小报》第七稿','校阅',P+'。开场先写八点？'],['周五','场馆来信',P+'。20:00 可进，'+answer]];
 const labels=['合','票','六','七','信'];
 const seq=matches.map(({text})=>{const ix=expected.findIndex(a=>a.every(w=>text.includes(w)));assert.notEqual(ix,-1);return labels[ix]});
 assert.deepEqual([...seq].sort(),(door==='从谈话接'?[...labels,'合']:[...labels]).sort());
 if(door==='查字')assert.deepEqual(seq,labels);
 return seq.join('');
}
async function first(topic,door){
 const f=await explore(topic+'入场',door);
 assert.equal(clarify(f.matches,'周五').choice,null);
 const {choice,scores}=clarify(f.matches,'周五，从场馆收到的那句，能告诉我几点就不让进了吗？');
 assert(choice);
 const opened=await press(choice);await check();
 const seq=evaluateCandidates(f.matches,topic,door);
 const q=topic==='读书夜'?'没说几点停止入场。20:30 是开场，不是停止入场。':'20:20 停止入场。有没有开场时间？这封信没写。';
 const actual=await text();assert(actual.includes(topic+' · 周五 · 场馆来信')&&actual.includes(q));
 const evidence=await p.locator('blockquote').innerText();assert(choice.includes(evidence));
 const metrics={seq,appear:f.matches.map(x=>x.move),scores,steps:f.walk.moves,down:f.walk.distance,open:f.open.scroll,backToPick:opened.scroll,actions:f.toList+1,evidence};
 await press('‹ 原路返回');assert.equal(await p.evaluate(()=>document.activeElement.innerText),choice);
 assert.equal(await p.locator('main').evaluate(el=>el.scrollTop),opened.top);
 if(door==='查字'){
  assert.equal(await p.inputValue('#term'),topic+'入场');
  const wrong=await press(f.matches[0].text);await press('‹ 原路返回');
  assert.equal(await p.inputValue('#term'),topic+'入场');assert.equal(await p.evaluate(()=>document.activeElement.innerText),f.matches[0].text);
  assert.equal(await p.locator('main').evaluate(el=>el.scrollTop),wrong.top);
 }
 return metrics;
}
const draftText=t=>t+'入场。席位待定。开场待定。';
async function revisit(topic,door,kind){
 const draft=kind==='draft',other=names.find(t=>t!==topic);
 const clue=draft?'周五《小报》第八稿':'轮椅走哪边？';
 const next='等我到旧桥。',elsewhere='另一天，另一边。';
 const expected=draft?[draftText(topic),13,15,'backward']:[next,3,5,'backward'];
 const verify=async()=>{
  const s=await text();assert(s.includes(topic+' · '+(draft?clue:'周五 · 单独查问')));
  if(!draft){assert(s.includes('轮椅走哪边？')&&s.includes('原问 · 已问过，没附稿'));assert(!s.includes('雨棚')&&!s.includes('西门'));
   assert(topic===names[0]?s.includes('「请从西」'):s.includes('没见回音')&&!s.includes('请从西'))}
  assert.deepEqual(await input(),expected);if(draft)assert.equal(await p.evaluate(()=>document.activeElement.id),'pen');
  await check();
 };
 // Wrong turn is deliberate; do not charge it to the discovery or third-visit route.
 const wrong=await press(topic,draft?'周六《小报》第八稿':'雨棚');await check();
 await press('‹ 原路返回');assert.equal(await p.locator('main').evaluate(el=>el.scrollTop),wrong.top);
 await press(topic,clue);await check();
 if(draft)assert.equal((await input())[0],draftText(topic));else await p.fill('#pen',next);
 await selector(expected[1],expected[2],expected[3]);await press('留在这里');await check();
 if(draft)assert((await text()).includes('开场后「待定」'));
 await press('回起点');await press(door);await press('我留的',topic,clue);await verify();
 await press('‹ 原路返回');await press(other,clue);await p.fill('#pen',elsewhere);await check();
 await press('回起点');const root=await check();assert.equal(await p.inputValue('#term'),'');
 const n=taps,a=await press(door),list=await check(),b=await press('我留的',topic,clue);await verify();
 const counted=taps-n;assert.equal(counted,2);assert.equal(b.seen,list.first);
 await press('‹ 原路返回');await press(other,clue);assert.equal((await input())[0],elsewhere);
 // A separate alternative, from a new neutral start with the same saved spot, not another independent person.
 await press('回起点');const again=await check();assert.deepEqual(again,root);
 const shortcut=await press('我留的',topic,clue);await verify();assert.equal(shortcut.seen,root.slip);
 return {actions:counted,gate:a.seen,mark:list.first,scroll:a.scroll+b.scroll,shortcut:shortcut.seen,shortScroll:shortcut.scroll,
  quick:root.quick,doors:root.doors,find:root.finder,caret:(await input()).slice(1)};
}
async function run(look,size,i,door,kind){
 const topic=names[i];here=[look,size[0],topic,door,kind].join('/');
 const root=await start(look,size);assert.equal(await p.inputValue('#term'),'');
 const content=await text();assert(!content.includes('周五')&&!content.includes('场馆')&&!content.includes('我留的'));
 const discovery=await first(topic,door),key=here.split('/').slice(0,4).join('/');
 if(cold.has(key))assert.deepEqual(cold.get(key),discovery);else cold.set(key,discovery);
 const third=kind==='only'?null:await revisit(topic,door,kind);
 out.rows.push({here,root,discovery,third});
}
async function edge(look,kind){
 here=`${look}/${kind}/edge`;await start(look,sizes[1],true);
 const draft=kind==='draft',target=draft?'周五《小报》第八稿':'轮椅走哪边？';
 const cold='封底暗记甲',fresh='折页侧注乙';
 const search=async q=>{await p.fill('#term',q);await press('查字');await check();return listText()};
 await p.fill('#quick','这句先不发。');const initial=await search('');assert.equal(initial.length,16);
 assert(initial[0].includes('入场和开场有区别吗？')&&initial.at(-1).includes('车票夹'));
 assert.equal(initial.some(s=>s.includes(cold)),false);
 for(const [q,n] of [[cold,0],['雨棚 轮椅',0],['场馆 纸票',0],['进场',0],['读书夜 待定',2],['轮椅走哪边',2],['请从西',1]])assert.equal((await search(q)).length,n);
 await press('回起点');await press('从谈话接');assert.equal((await listText()).length,18);
 await press('车票夹');await p.fill('#pen','另一张车票。');await press('‹ 原路返回');await press('按事看');
 assert.equal((await listText()).length,16);await press('车票夹');assert.equal((await input())[0],'另一张车票。');await press('‹ 原路返回');
 await press('读书夜',target);
 if(draft){
  await selector(13,15,'forward');await press('留在这里');await press('回起点');await press('我留的');
  assert.deepEqual((await input()).slice(1),[13,15,'forward']);
  await p.keyboard.insertText(fresh);await press('在校阅里看');
  assert((await p.evaluate(()=>document.activeElement.innerText)).includes(fresh));
  await p.keyboard.press('Enter');await check();assert.equal((await input())[0],'读书夜入场。席位待定。开场'+fresh+'。');
  await press('在排期里看');await p.keyboard.press('Enter');assert((await input())[0].includes(fresh));
  assert((await text()).includes('稿已改，只回整份'));assert.deepEqual((await input()).slice(1,3),[0,0]);
  await selector(8,10,'backward');await press('在校阅里看');await p.keyboard.press('Enter');await p.fill('#pen','已经改掉的整份。'+fresh);
  await press('‹ 原路返回');await press('‹ 返回');assert.deepEqual((await input()).slice(1,3),[0,0]);
 }else{
  await p.fill('#pen',fresh);await press('留在这里');await press('回起点');await press('我留的');assert.equal((await input())[0],fresh);
 }
 const before=await input();await p.selectOption('#look',styles[(styles.indexOf(look)+1)%3]);await check();assert.deepEqual(await input(),before);
 await p.selectOption('#look',look);await press('取消留处');assert.equal((await input())[0],before[0]);
 await press('回起点');assert(!(await text()).includes('我留的'));
 await press('按事接');await press('读书夜',target);await press('留在这里');await press('回起点');
 await press('按事接');await press('观星夜',target);await press('留在这里');await press('回起点');await press('看我留的 2 处');
 await p.evaluate(()=>{window.old=[...document.querySelectorAll('main button')].find(el=>el.innerText.includes('读书夜'))});
 await press('我留的','读书夜',target);await p.locator('article summary').click();await press('模拟收回这一处');
 await p.evaluate(()=>window.old.click());await check();const after=await text();assert(after.includes('观星夜')&&!after.includes('读书夜'));
 assert.equal(await p.inputValue('#quick'),'这句先不发。');
 for(const d of ['从谈话接','按事接','查字']){
  await press('回起点');await press(d);await check();const lines=await listText();
  assert.equal(lines.length,d==='从谈话接'?(draft?16:17):15);
  assert(!lines.some(s=>s.includes('读书夜')&&s.includes(target)));
  const a11y=await p.locator('main').ariaSnapshot();assert(!a11y.includes(fresh));
  for(const row of a11y.split('\n').filter(s=>s.includes('button')))assert(!(row.includes('读书夜')&&row.includes(target)));
 }
 assert.equal((await search(fresh)).length,0);assert.equal((await search('读书夜入场')).length,draft?4:5);
 assert.equal((await search('读书夜 轮椅')).length,draft?1:0);
 await press('回起点');await p.setViewportSize({width:640,height:360});await check();await press('我留的','观星夜');await check();
 out.edges.push({here,initial:initial.length,retained:await p.locator('h1').innerText()});
}
// Distinct from the scan: known-route checks with Playwright pointer events and Enter at 2x type.
async function pointer(look,door){
 here=`${look}/${door}/pointer`;await start(look,[320,568,36]);
 const click=async name=>{step=String(name);await p.getByRole('button',{name}).click();await check()};
 const term=p.getByRole('textbox',{name:'查可读原话、稿和来信'});
 await term.fill('观星夜入场');await term.press('Enter');await check();assert.equal((await listText()).length,5);
 await click(/观星夜.*场馆来信/);assert((await text()).includes('20:20 停止入场'));await click('回起点');
 await click(door);step='双倍选周五合稿';
 const group=door==='从谈话接'?p.getByRole('region',{name:'读书夜 · 校阅'}):p.locator('main');
 await group.getByRole('button',{name:/读书夜.*周五《小报》第八稿/}).click();await check();
 await selector(13,15,'backward');await click('留在这里');await click('回起点');await click(/我留的/);
 const actual=await input();assert.deepEqual(actual,[draftText(names[0]),13,15,'backward']);
 out.pointers.push({here,caret:actual.slice(1)});
}
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME_BIN,args:['--disable-gpu','--disable-background-networking']});
 try{
  out.browser=b.version();p=await b.newPage({offline:true,reducedMotion:'reduce',serviceWorkers:'block'});p.setDefaultTimeout(3500);
  p.on('request',r=>r.url()===url?out.loads++:out.errors.push('unexpected request'));p.on('pageerror',e=>out.errors.push(String(e)));
  await p.route('**/*',r=>r.request().url()===url?r.continue():r.abort());
  for(const size of smoke?[sizes[1]]:sizes)for(const look of smoke?['night']:styles){
   const flip=(sizes.indexOf(size)+styles.indexOf(look))%2;
   for(const i of [flip,1-flip])for(const d of i?['按事接','查字','从谈话接']:['从谈话接','查字','按事接'])
    for(const kind of d==='查字'?['only']:['draft','query'])await run(look,size,i,d,kind);
  }
  for(const look of smoke?['night']:styles)for(const k of ['draft','query'])await edge(look,k);
  for(const look of smoke?['night']:styles)for(const d of ['从谈话接','按事接'])await pointer(look,d);
  assert.equal(cold.size,smoke?6:72);assert.equal(out.rows.length,smoke?10:120);assert.equal(out.loads,out.rows.length+out.edges.length+out.pointers.length);
  assert.equal(new Set(out.rows.map(r=>r.here)).size,out.rows.length);assert.deepEqual(out.errors,[]);
  console.log(JSON.stringify(out));
 }finally{await b.close()}
})().catch(e=>{console.error('FAIL',here,step,e);process.exitCode=1});
