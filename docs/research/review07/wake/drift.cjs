'use strict';
// Compare alternative target placements within one viewport and the very same trial.
const {chromium}=require('playwright-core');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url'),{join}=require('node:path');
const url=pathToFileURL(join(__dirname,'wake.html')).href;
async function run(b){
 const p=await b.newPage({offline:true,reducedMotion:'reduce'}),errors=[],rows=[];
 p.on('pageerror',e=>errors.push(String(e)));await p.goto(url);
 await p.evaluate(()=>{document.getElementById('film').click();document.getElementById('work').click()});
 await p.fill('#cueEdit','潮'.repeat(40));
 for(const [width,height,font,forced] of [[390,844,18],[320,568,24],[640,360,20],[912,760,18],[320,568,36,1]]){
  await p.setViewportSize({width,height});await p.emulateMedia({forcedColors:forced?'active':'none'});
  const batch=await p.evaluate(font=>{
   document.documentElement.style.fontSize=font+'px';const $=k=>document.getElementById(k),out=[];
   for(const look of ['day','night','press'])for(const mode of ['film','lines']){
    $(look).click();$(mode).click();
    const bar=$('play').parentElement,rail=$('pano'),clock=$('clock'),r=$('seek');
    function collect(){const y=[],cost=[];
     for(const n of [0,29,30,64,65,74,75,76,84,85,109,110,119,120,149]){
      r.value=n;r.dispatchEvent(new Event('input',{bubbles:true}));const box=k=>$(k).getBoundingClientRect();
      y.push(box('play').top+scrollY);
      if(n===75)cost.push(Math.round(box('caption').top-box('view').bottom),Math.round(box('view').top-box('lamp').bottom));
     }
     return [Math.round(Math.max(...y)-Math.min(...y)),...cost];
    }
    const present=collect();clock.after(bar,rail);const below=collect();
    $('caption').before(bar,rail);const between=collect();
    out.push({look,mode,below,between,present});
   }return out;
  },font);
  rows.push({width,height,font,batch});
 }
 console.log(JSON.stringify(rows));assert.deepEqual(errors,[]);
 for(const {batch} of rows)for(const {present} of batch)assert.equal(present[0],0);
}
(async()=>{const b=await chromium.launch({executablePath:process.env.CHROME_BIN,args:['--disable-gpu','--no-sandbox']});try{await run(b)}finally{await b.close()}})().catch(e=>{console.error(e);process.exitCode=1});
