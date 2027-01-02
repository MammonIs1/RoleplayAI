'use strict';
// Change one condition while a real page control is still in hand. No page globals.
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const {join}=require('node:path');
const {chromium}=require('playwright-core');
const local=pathToFileURL(join(__dirname,'seal.html')).href;
const paths={
 writing:[],openDraft:['write2'],why:['mode','clue'],meet:['mode','meet'],south:['mode','south'],
 preview:['mode','try'],adopted:['mode','try','apply'],undo:['mode','try','apply','remove'],
 before:['mode','try','apply','t0'],after:['mode','try','apply','t2'],
 seen:['mode','try','apply','t2','swap','south'],
 short:['mode','try','apply','short'],
 draftChange:['write0','mode','t1','try'],afterReturn:['write2','mode','t1','try','apply','toDraft']
};
function cut({paths,mode,look,test}){
 const by=k=>document.getElementById(k),txt=k=>by(k)?.textContent??'';
 const hidden=/初八|归期|水痕|归帆|阿芜|青禾|拆读|等灯|递信|北渡|南市|重逢|信封|旧戏|旅客|渡工|灯下|封口|她早知道|天亮再走|纸上试句|拟给助手|初遇|晚风/;
 let calls=0,checks=0,point='';
 const check=(ok,why)=>{if(!ok)throw Error(`${mode}/${look}/${test}/${point}: ${why}`);checks++;};
 const tap=(...list)=>{for(const key of list){const e=by(key==='mode'?mode:key);if(!e||e.disabled)throw Error(point+' unavailable: '+key);e.click();calls++;}};
 const visible=()=>by('main').outerHTML+by('lab').outerHTML+document.title;
 const first='把信放在灯下。',draft='晚风\n <i>原字</i>。';
 const init=by('draft');check(init.value===first,'first');
 init.value=draft;init.setSelectionRange(0,2,'backward');init.dispatchEvent(new Event('input',{bubbles:true}));
 for(const [name,route] of Object.entries(paths)){
  point=name;
  tap(look,...route);
  const old=by('apply')||by('back')||by('try')||by('remove')||by('t1')||by(mode);
  check(old&&old.isConnected,'old control');
  tap(test);old.click();
  check(!old.isConnected,'detached');
  if(test==='lock'){
   check(!hidden.test(visible())&&by('closed')&&document.activeElement===by('title'),'closed');
   tap('night','press','day','plain');check(!hidden.test(visible())&&by('answer'),'plain');
   tap('return');check(!hidden.test(visible())&&!by('apply')&&by('restore'),'return');
   tap('restore');check(!by('apply')&&by('draft'),'restored');tap(mode);
  }else check(!by('apply')&&txt('status').includes('作废'),'revision');
  tap('t1');check(txt('offer')==='拟给助手｜只见信封。'&&!by('remove'),'not carried over');
  if(by('short').getAttribute('aria-pressed')==='true')tap('short');
  tap('try');old.click();check(by('apply')&&txt('after')==='改后拟给｜封口添了一道水痕，信还没拆。','new preview not committed');
  tap('cancel');
  if(route.includes('write2'))check(txt('draftLabel').includes('拆读'),'wrong draft');
  if(route.includes('write0'))check(txt('draftLabel').includes('递信'),'wrong draft');
  if(by('write1'))tap('write1');
  const d=by('draft');check(d.value===draft&&d.selectionStart===0&&d.selectionEnd===2&&d.selectionDirection==='backward'&&!document.querySelector('main i'),'own selection');
 }
 return {mode,look,test,cases:Object.keys(paths).length,calls,checks};
}
async function main(){
 const b=await chromium.launch({executablePath:process.env.CHROME_BIN,args:['--no-sandbox','--disable-gpu']});
 const rows=[],errors=[];let enter=0;
 try{
  const p=await b.newPage({offline:true,viewport:{width:320,height:568},forcedColors:'active',reducedMotion:'reduce'});
  p.on('request',r=>{if(r.url()!==local)errors.push('external');});p.on('pageerror',e=>errors.push(e.message));
  for(const mode of ['event','person'])for(const look of ['day','night','press']){
   for(const test of ['lock','revision']){
    await p.goto(local);rows.push(await p.evaluate(cut,{mode,look,test,paths}));
   }
   await p.goto(local);
   for(const key of [look,mode,'try','night','day','press','apply','swap','t2','t0','t1','south','back','toDraft']){
    await p.locator('#'+key).focus({timeout:2500});await p.keyboard.press('Enter');enter++;
    if(key==='apply'||key==='swap'||key==='t1'||key==='back')assert.equal(await p.locator('#offer').textContent(),'拟给助手｜封口添了一道水痕，信还没拆。');
    if(key==='t2'||key==='south')assert.equal(await p.locator('#offer').textContent(),'拟给助手｜我初八归。');
    if(key==='t0')assert.equal(await p.locator('#offer').textContent(),'拟给助手｜只见信封。');
    if(key==='toDraft')assert.equal(await p.evaluate(()=>document.activeElement.id),'draft');
   }
  }
  assert.deepEqual(errors,[]);console.log(JSON.stringify({rows,enter,errors},null,1));
 }finally{await b.close();}
}
main().catch(e=>{console.error(e);process.exitCode=1;});
