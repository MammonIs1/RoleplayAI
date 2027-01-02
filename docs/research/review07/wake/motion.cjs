'use strict';
// Read the visible scene and the exported bytes. No calls to the specimen's model.
const {chromium}=require('playwright-core');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url'),{join}=require('node:path');
const url=pathToFileURL(join(__dirname,'wake.html')).href;
async function run(browser){
 const errors=[],outside=[];
 const p=await browser.newPage({offline:true,viewport:{width:390,height:844},reducedMotion:'no-preference'});
 p.on('pageerror',e=>errors.push(String(e)));p.on('request',r=>{if(r.url()!==url&&!r.url().startsWith('blob:'))outside.push(r.url())});
 p.setDefaultTimeout(7500);
 await p.addInitScript(()=>{const create=URL.createObjectURL.bind(URL);window.captured=[];URL.createObjectURL=x=>{captured.push(x);return create(x)}});
 await p.goto(url);const id=x=>p.locator('#'+x);
 const go=(...ks)=>p.evaluate(ids=>{for(const k of ids){const b=document.getElementById(k);if(!b||b.disabled)throw Error('inactive: '+k);b.click()}},ks);
 const jump=n=>p.evaluate(n=>{const r=document.getElementById('seek');r.value=n;r.dispatchEvent(new Event('input',{bubbles:true}))},n);
 const results=[];let original;
 for(const late of [false,true])for(const cut of [false,true]){
  await go('restart');if(late)await go('swap');await go('film');
  if(cut)await go('work','suggest','inspect','adopt');
  const base=cut?50:0,word=cut?'灯亮了。':'等灯。';
  const samples=await p.evaluate(base=>{
   const $=k=>document.getElementById(k),r=$('seek'),c=$('view').getContext('2d',{willReadFrequently:true});
   const all=[],clock=$('clock'),light=$('lamp'),caps=$('caption');
   for(const step of [1,-1])for(let n=step>0?base:199;n<200&&n>=base;n+=step){
    r.value=n-base;r.dispatchEvent(new Event('input',{bubbles:true}));
    const lamp=Array.from(c.getImageData(741,118,1,1).data).slice(0,3);
    // Bounds of the dark hull across a scanline of otherwise bright water.
    const slice=c.getImageData(0,305,960,1).data;let left=960,right=-1;
    for(let x=0;x<960;x++)if(slice[4*x]===16&&slice[4*x+1]===38&&slice[4*x+2]===56){left=Math.min(left,x);right=x}
    all.push({clock:Array.from(clock.children,e=>e.textContent),tone:light.textContent,lit:lamp,
     left,right,caps:Array.from(caps.children,e=>[e.firstChild.textContent,e.lastChild.textContent]),
     rows:Array.from(document.querySelectorAll('button[aria-current=true] b'),b=>b.textContent),
     edges:[$('prev').disabled,$('after').disabled]});
   }return all;
  },base);
  const len=200-base;assert.equal(samples.length,len*2);const forward=samples.slice(0,len);assert.deepEqual(forward,samples.slice(len).reverse());
  const counts=[0,0,0],offset=late?10:0;
  for(const [i,s] of forward.entries()){
   const n=i+base,exp=[];if(n<50)exp.push(['序','北岸']);if(n>=40&&n<80)exp.push(['一','等灯。']);if(n>=115&&n<135)exp.push(['水','潮在涨。']);if(n>=125+offset&&n<160+offset)exp.push(['二',word]);if(n>=170)exp.push(['尾','船过了。']);
   assert.deepEqual(s.caps,exp,`visible ${n}`);assert.deepEqual(s.rows,exp.map(a=>a[0]));counts[exp.length]++;
   assert.deepEqual(s.clock,[`原片 ${(n*.04).toFixed(2)} 秒 · 幅 ${n}`,`成片 ${(i*.04).toFixed(2)} 秒 · 幅 ${i}`]);
   assert.deepEqual(s.edges,[!i,n===199]);assert.ok(s.tone.startsWith(n<125?'灯未亮':n===125?'灯刚亮':'灯亮着'));
   assert.deepEqual(s.lit,n<125?[33,55,74]:[255,247,204],`light pixel ${n}`);
   assert.ok(s.tone.endsWith(n<149?'船向灯驶来':n<197?'船正过灯下':'船已过灯下'),`boat description ${n}`);
   assert.ok(s.right>=s.left&&s.right-s.left>100,`hull missing at ${n}: ${s.left},${s.right}`);
   if(i>=10)assert.ok(s.right>forward[i-10].right+20,'boat not advancing');
  }
  const pixels=forward.map(s=>[s.lit,s.left,s.right]);if(!original)original=pixels;else assert.deepEqual(pixels,original.slice(base));
  await go('save','read');await p.waitForSelector('#receipt li');
  const raw=await p.evaluate(()=>captured.at(-1).text());
  const expected=[['序',0,2000,'北岸'],['一',1600,3200,'等灯。'],['水',4600,5400,'潮在涨。'],['二',late?5400:5000,late?6800:6400,word],['尾',6800,8000,'船过了。']].slice(cut?1:0).map(([k,a,b,t])=>[k,Math.max(0,a-(cut?2000:0)),b-(cut?2000:0),t]);
  const blocks=raw.split('\n\n');assert.equal(blocks.shift(),'WEBVTT');assert.equal(blocks.pop(),'');
  const ms=s=>{assert.match(s,/^00:00:0[0-8]\.\d{3}$/);return Number(s.slice(6).replace('.',''))};
  const parsed=blocks.map(block=>{const [name,range,text,...extra]=block.split('\n');assert.equal(extra.length,0);return [name,...range.split(' --> ').map(ms),text]});assert.deepEqual(parsed,expected);
  results.push({late,cut,counts,scans:samples.length,raw:parsed});
 }
 await go('restart','film');await jump(118);await id('play').click();await p.waitForFunction(()=>Number(document.getElementById('seek').value)>=126);await id('play').click();
 const paused=await id('seek').inputValue();assert.ok(+paused>=126&&+paused<199);
 await p.evaluate(()=>new Promise(resolve=>{const t=performance.now();function tick(x){if(x-t>170)resolve();else requestAnimationFrame(tick)}requestAnimationFrame(tick)}));
 assert.equal(await id('seek').inputValue(),paused);await id('seek').focus();await p.keyboard.press('Home');assert.equal(await id('seek').inputValue(),'0');
 await jump(193);await id('play').click();await p.waitForFunction(()=>document.getElementById('play').textContent==='重播');assert.equal(await id('seek').inputValue(),'199');
 await id('play').click();await p.waitForFunction(()=>Number(document.getElementById('seek').value)<80);await go('revoke');assert.equal(await p.locator('canvas').count(),0);
 assert.deepEqual(errors,[]);assert.deepEqual(outside,[]);console.log(JSON.stringify({results,play:'crossed light, paused, keyboard Home, ended, replayed, revoked',errors,outside}));
}
(async()=>{const b=await chromium.launch({executablePath:process.env.CHROME_BIN,args:['--disable-gpu','--no-sandbox']});try{await run(b)}finally{await b.close()}})().catch(e=>{console.error(e);process.exitCode=1});
