'use strict';
// Local synthetic study. Headless desktop Chromium, CSS px, not device evidence.
const {chromium}=require('playwright-core'),assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url'),{join}=require('node:path');
const url=pathToFileURL(join(__dirname,'wake.html')).href;
const variants=['day','night','press'],sizes=[[390,844,18],[320,568,24],[640,360,20],[912,760,18],[320,568,36,1]];
const tally={states:0,pointer:0,dom:0,key:0,loss:0,reads:0},rows=[],errors=[];
function measure(groups){
 const $=k=>document.getElementById(k),r=e=>e.getBoundingClientRect(),issues=[],m={};
 if(document.documentElement.scrollWidth>innerWidth+1)issues.push('horizontal');
 const ids=Array.from(document.querySelectorAll('[id]'),e=>e.id);if(new Set(ids).size!==ids.length)issues.push('id');
 const controls=Array.from(document.querySelectorAll('button,input,textarea,summary')).filter(e=>e.getClientRects().length);
 for(const [i,e] of controls.entries()){
  const a=r(e);if(a.width<47.99||a.height<47.99||a.left< -1||a.right>innerWidth+1||e.scrollWidth>e.clientWidth+1)issues.push([e.id,a.width,a.height,a.left,a.right,e.scrollWidth,e.clientWidth]);
  for(const x of controls.slice(i+1)){const b=r(x);if(Math.min(a.bottom,b.bottom)>Math.max(a.top,b.top)+1&&Math.min(a.right,b.right)>Math.max(a.left,b.left)+1)issues.push([e.id,x.id])}
 }
 const walker=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT),range=document.createRange();
 while(walker.nextNode()){const t=walker.currentNode;if(!t.nodeValue.trim()||t.parentElement.closest('style,script,textarea'))continue;range.selectNodeContents(t);
  for(const b of range.getClientRects())if(b.width&&(b.left< -1||b.right>innerWidth+1))issues.push([t.nodeValue.slice(0,10),b.left,b.right]);}
 for(const [name,keys] of Object.entries(groups)){
  const rs=keys.map(k=>{if(!$(k)?.getClientRects().length)throw Error(k);return r($(k))});
  const top=Math.min(...rs.map(b=>b.top)),end=Math.max(...rs.map(b=>b.bottom));
  m[name]=[Math.max(0,Math.ceil((end+scrollY-innerHeight-1)/(innerHeight/2))),+(end-top<=innerHeight+1),+(end+scrollY<=innerHeight+1)];
 }
 return {issues,m};
}
async function route(p,[width,height,font,forced],look,mode){
 const test=[width,height,font,look,mode].join('/'),data={test};
 const id=k=>p.locator('#'+k),text=k=>id(k).innerText();
 async function point(...keys){for(const k of keys){await id(k).click();tally.pointer++}}
 async function go(...keys){await p.evaluate(ids=>{for(const k of ids){const e=document.getElementById(k);if(!e||e.disabled)throw Error('inactive '+k);e.click()}},keys);tally.dom+=keys.length}
 async function check(name,groups={}){const {issues,m}=await p.evaluate(measure,groups);assert.deepEqual(issues,[],test+' '+name+' '+JSON.stringify(issues));Object.assign(data,m);tally.states++}
 async function key(k,name){await id(k).focus();await p.keyboard.press(name);tally.key++}
 async function read(){await go('read');await p.waitForSelector('#receipt li');tally.reads++;
  const lines=await p.locator('#receipt li').allTextContents();assert.deepEqual(lines,['一 · 0.00–1.20 · 等灯。','水 · 2.60–3.40 · 潮在涨。','二 · 3.00–4.40 · '+custom,'尾 · 4.80–6.00 · 船过了。']);}
 const custom='灯 <亮> & 已亮。',draft='还有下一幕。能再看一遍船尾吗？';
 await p.setViewportSize({width,height});await p.emulateMedia({forcedColors:forced?'active':'none',reducedMotion:'reduce'});await p.goto(url);
 await p.evaluate(font=>document.documentElement.style.fontSize=font+'px',font);
 await go(look);await check('ask');await id('next').fill(draft);await id('next').evaluate(e=>e.setSelectionRange(1,5,'backward'));
 await point(mode);assert.equal(await id('seek').inputValue(),'125');
 await check('watch',{film:['view','lamp','caption','clock','light'],list:['listTitle','row1','row2','row3'],both:['lamp','view','caption','clock','light','listTitle','row1','row2','row3']});
 await key('prev','Enter');assert.equal(await id('seek').inputValue(),'124');await key('after','Enter');assert.equal(await id('seek').inputValue(),'125');
 await point('back');assert.equal(await id('next').inputValue(),draft);assert.deepEqual(await id('next').evaluate(e=>[e.selectionStart,e.selectionEnd,e.selectionDirection,e===document.activeElement]),[1,5,'backward',true]);
 await go(mode,'row1','work');assert.equal(await id('seek').inputValue(),'0');assert.match(await text('cutbox'),/幅 40 已剪去/);await check('start');
 await point('suggest','inspect');await check('compare',{decision:['verdict'],proof:['proof124','spot125','verdict']});
 await go('revise','discard');assert.equal(await id('seek').inputValue(),'40');assert.match(await text('row3'),/等灯。/);await check('discard');
 await go('light','work','suggest');await id('cueEdit').fill('两行\n不留');assert.ok(await id('inspect').isDisabled());
 await id('cueEdit').fill('');assert.ok(await id('inspect').isDisabled());
 await id('cueEdit').fill('潮'.repeat(40));await check('wide text');await id('cueEdit').fill(custom);await check('edit');
 await go(mode==='film'?'lines':'film',variants[(variants.indexOf(look)+1)%3],mode,look);
 assert.equal(await id('cueEdit').inputValue(),custom);assert.equal(await id('seek').inputValue(),'75');
 await go('inspect','spot124');assert.equal(await id('seek').inputValue(),'74');await go('after');assert.equal(await id('seek').inputValue(),'75');
 await point('inspect','adopt');assert.equal(await id('seek').inputValue(),'75');await check('adopt');assert.equal(await id('row3').locator('bdi').textContent(),custom);
 await go('save');await read();await check('parcel');await id('receipt').locator('summary').evaluate(e=>e.click());tally.dom++;await check('raw');
 await go('work');assert.ok(await id('inspect').isDisabled());await id('cueEdit').fill('后来改的字。');await go('inspect','adopt');await read();
 await go('back');assert.equal(await id('next').inputValue(),draft);await check('after');
 for(const event of ['swap','break','revoke'])for(const state of ['trial','confirm','copy']){
  tally.dom+=await p.evaluate(({mode,custom,state,event})=>{
   const $=k=>document.getElementById(k);let count=0;
   const click=(...ks)=>{for(const k of ks){if(!$(k)||$(k).disabled)throw Error(k);$(k).click();count++}};
   const fill=v=>{$('cueEdit').value=v;$('cueEdit').dispatchEvent(new Event('input',{bubbles:true}))};
   click('restart',mode,'work','suggest');if(state==='copy'){fill(custom);click('inspect','adopt','save','work','suggest')}
   fill('还没采用的字。');if(state!=='trial')click('inspect');window.staleButton=$('adopt')||$('inspect');$('tests').open=true;$(event).focus();return count;
  },{mode,custom,state,event});await check(event+'-before');
  await p.keyboard.press('Enter');tally.key++;tally.loss++;
  const seen=await p.evaluate(()=>{window.staleButton.click();const $=k=>document.getElementById(k);return {snapshot:[$('app').textContent,...Array.from(document.querySelectorAll('textarea'),e=>e.value)].join('\n'),draft:$('next')?.value,old:!!$('adopt'),image:!!document.querySelector('canvas')}});tally.dom++;await check(event+'-after');
  const {snapshot}=seen;assert.doesNotMatch(snapshot,/还没采用的字。/);assert.equal(seen.draft,draft);assert.equal(seen.old,false);
  if(event==='swap'){await go(mode);assert.equal(await text('caption').then(v=>v.replace(/\s/g,'')),'水潮在涨。');await go('row3');assert.equal(await id('seek').inputValue(),state==='copy'?'85':'135')}
  else{assert.equal(seen.image,false);if(event==='break')assert.match(snapshot,/潮在涨。/);else assert.doesNotMatch(snapshot,/潮在涨。|等灯。|船过了。|灯 <亮>/)}
  if(state==='copy')await read();else assert.equal(await id('read').count(),0);
 }
 rows.push(data);console.error(test,'ok');
}
(async()=>{const b=await chromium.launch({executablePath:process.env.CHROME_BIN,args:['--disable-gpu','--no-sandbox']});
 try{const p=await b.newPage({offline:true});p.setDefaultTimeout(7500);p.on('pageerror',e=>errors.push(String(e)));p.on('request',req=>{if(req.url()!==url&&!req.url().startsWith('blob:'))errors.push(req.url())});
 for(const s of sizes)for(const l of variants)for(const m of ['film','lines'])await route(p,s,l,m);
 assert.deepEqual(errors,[]);console.log(JSON.stringify({rows,tally,errors},null,1));
 }finally{await b.close()}})().catch(e=>{console.error(e);process.exitCode=1});
