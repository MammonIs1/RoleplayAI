'use strict';
// Separate from the blind review's frozen check.cjs: explicitly test real layout and order changes.
const {chromium}=require('playwright-core');
const assert=require('node:assert/strict');
const uri=require('node:url').pathToFileURL(require('node:path').join(__dirname,'kite.html')).href;
const themes=['day','night','press'];
function read(stage){
 const by=id=>document.getElementById(id);
 const pressed=['day','night','press'].filter(id=>by(id).getAttribute('aria-pressed')==='true');
 const nodes=stage==='choice'?['current','past']:['quote','target'];
 const first=by(nodes[0]),second=by(nodes[1]);
 const before=Boolean(first.compareDocumentPosition(second)&Node.DOCUMENT_POSITION_FOLLOWING);
 const a=first.getBoundingClientRect(),b=second.getBoundingClientRect();
 const ahead=a.bottom<=b.top+1?true:b.bottom<=a.top+1?false:a.right<=b.left+1?true:b.right<=a.left+1?false:null;
 const proof=stage==='choice'
  ?[Boolean(by('inline')),Boolean(by('receiver')),by('N').ariaPressed,by('low').ariaPressed]
  :[first.textContent,second.textContent,sheet?.edition,sheet?.recipient,sheet?.temperature,Boolean(by(stage==='check'?'keep':'finish'))];
 return [document.body.className,pressed,before,ahead,proof,by('draft').value,getComputedStyle(document.body).getPropertyValue('--paper').trim()];
}
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROME_BIN,args:['--no-sandbox','--disable-gpu','--disable-background-networking']});
 let checks=0,flips=0,paths=0;const errors=[];
 try{
  for(const [width,height,font] of [[390,844,18],[320,568,24],[640,360,20],[912,760,18],[320,568,36]]){
   const p=await browser.newPage({viewport:{width,height},offline:true,reducedMotion:'reduce',forcedColors:font===36?'active':'none'});
   p.on('pageerror',err=>errors.push(err.message));p.on('request',r=>{if(r.url()!==uri)errors.push('unexpected request');});
   const go=async(...ids)=>p.evaluate(ids=>ids.forEach(id=>document.getElementById(id).click()),ids);
   for(const mode of ['line','station']){
    await p.goto(uri);await p.evaluate(n=>document.documentElement.style.fontSize=n+'px',font);
    await p.locator('#draft').fill('20:40 开演');await go(mode,'N','low');
    for(const stage of ['choice','check','kept']){
     if(stage==='check')await go('check');if(stage==='kept')await go('keep');
     for(const theme of themes){
      await go(theme);
      for(let step=0;step<(stage==='choice'?3:1);step++){
       if(step){await p.locator('#swap').press('Enter');flips++;}
       const lineFirst=step===1?mode==='station':mode==='line';
       const proof=stage==='choice'?[lineFirst,!lineFirst,'true','true']:['20:40 开演','北站纸鸢 · 温度 0.2',3,'N',0.2,true];
       assert.deepEqual(await p.evaluate(read,stage),[theme,[theme],lineFirst,lineFirst,proof,'20:40 开演',{day:'#fbfaf4',night:'#101b33',press:'#ffedce'}[theme]],
        [width,font,mode,stage,theme,step].join('/'));
       checks++;
      }
     }
    }
    await go('finish');assert.deepEqual(await p.evaluate(()=>[sheet,document.getElementById('draft').value,document.activeElement.id]),[null,'20:40 开演','draft']);paths++;
   }
   await p.close();
  }
  assert.deepEqual([checks,flips,paths,errors],[150,60,10,[]]);console.log(JSON.stringify({checks,flips,paths,errors}));
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
