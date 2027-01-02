'use strict';
// Standalone local fixture. Expected times are transcribed, not imported from the page.
const {chromium}=require('playwright-core');
const {pathToFileURL}=require('node:url');
const {join}=require('node:path');
const assert=require('node:assert/strict');
const uri=pathToFileURL(join(__dirname,'ripple.html')).href;
const views=[[390,844,18],[320,568,24],[640,360,20],[912,760,18],[320,568,36,true]];
const themes=['day','night','press'];
const tips={8:['32','35','14','5'],12:['28','31','10','9'],15:['25','28','7','12']};
const base='提前 12 分 · 蓝光 20:18–20:21 · 白光 20:30';
const lamp=n=>n?`提前 ${n} 分 · 蓝光 20:${tips[n][0]}–20:${tips[n][1]} · 白光 20:40`:base;
const waiting=n=>n?`比原单：蓝光晚 ${tips[n][2]} 分，白光晚 10 分。蓝光灭后 ${tips[n][3]} 分开演。`:'按乙看，旧蓝光灭后还要等 19 分钟才开演。';
const mails={B:'周五北岸，改为 20:40 开演。入场时间不变。',C:'周五南岸，20:40 开演。',D:'周五北岸，改为 20:'};
const P='20:30 开演',Q='20:40 开演',M='开演时间请见现场通知';
const old='20:30，和给我的那行相同。',line='信上写着，20:30 开船。';
const words='  下一问：20:30 <i>开船</i>吗？\n　别把这一行给纸鸢。';
let route='',counts={loads:0,pointer:0,dom:0,keys:0,fills:0,words:0,geometry:0},errors=[],results=[];
const matrices=[];
// Additional 390px cases activate controls in the document, separate from the pointer counts.
function matrix(mode){
  const get=id=>document.getElementById(id),text=id=>get(id)?.textContent;
  let presses=0;
  function go(...ids){for(const id of ids){if(!id)continue;if(!get(id))throw Error('missing '+id);get(id).click();presses++;}}
  const shift=id=>mode==='single'?'show'+id:'';
  const begin=()=>go('redo','caseB',mode);
  const capture=()=>[text('savedP'),text('savedL'),text('line'),text('oldAnswer')];
  const cases=[];
  for(const n of [8,12,15]){
    for(const scope of ['none','P','L','PL']){
      begin();go(scope.includes('P')?'pickP':'',shift('L'),'gap'+n,scope.includes('L')?'pickL':'');
      if(scope==='none')go('cancel','liveCopy');else go('review','accept');
      cases.push([scope,n,capture()]);go('home');
    }
    for(const order of ['P-L','L-P']){
      begin();if(order==='P-L')go('pickP','review','accept','again','gap'+n,'pickL');
      else go(shift('L'),'gap'+n,'pickL','review','accept','again','pickP');
      go('review','accept');cases.push([order,n,capture()]);go('home');
    }
    begin();go('pickP',shift('L'),'gap'+n,'pickL','review','race');
    if(get('accept')||get('review')||get('pickP'))throw Error('outdated control');
    go(shift('L'),'pickL','review','accept');cases.push(['M-L',n,capture()]);go('home');
  }
  return {cases,presses};
}
function layout(spec){
  const by=id=>document.getElementById(id),box=e=>e.getBoundingClientRect(),issues=[];
  if(document.documentElement.scrollWidth>innerWidth+1)issues.push('page overflow');
  for(const b of document.querySelectorAll('button,textarea')){
    if(!b.getClientRects().length)continue;
    const {left,right,width,height}=box(b);
    if(left< -1||right>innerWidth+1||width<47.9||height<47.9)issues.push([b.id,left,right,width,height]);
  }
  const walker=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT),range=document.createRange();
  while(walker.nextNode()){
    const t=walker.currentNode;
    if(!t.nodeValue.trim()||t.parentElement.closest('script,style,textarea,#live'))continue;
    range.selectNodeContents(t);
    for(const r of range.getClientRects())if(r.left< -1||r.right>innerWidth+1)issues.push([t.nodeValue.slice(0,20),r.left,r.right]);
  }
  const ret={};
  for(const [key,ids] of Object.entries(spec)){
    const boxes=ids.map(id=>{const e=by(id);if(!e?.getClientRects().length)throw Error('not laid out: '+id);return box(e);});
    const max=Math.max(...boxes.map(b=>b.bottom)),min=Math.min(...boxes.map(b=>b.top));
    ret[key]=Math.max(0,Math.ceil((max-innerHeight-1)/(innerHeight/2)));
    ret[key+'Fit']=Number(min>=-1&&max<=innerHeight+1);
  }
  return {issues,ret};
}
async function run(browser,[width,height,font,forced=false],theme,mode){
  const pair=mode==='together';route=[width,height,font,theme,mode].join('/');
  const c=await browser.newContext({viewport:{width,height},deviceScaleFactor:2,offline:true,forcedColors:forced?'active':'none',reducedMotion:'reduce'});
  const page=await c.newPage();page.setDefaultTimeout(4000);
  page.on('pageerror',e=>errors.push([route,e.message]));
  page.on('request',r=>{if(r.url()!==uri)errors.push([route,'non-local request']);});
  page.on('console',m=>{if(m.type()==='error')errors.push([route,m.text().slice(0,100)]);});
  const node=id=>page.locator('#'+id);
  const click=async(id,pointer=false)=>{
    if(pointer){await node(id).click();counts.pointer++;}
    else{await node(id).evaluate(e=>e.click());counts.dom++;}
  };
  const key=async k=>{await page.keyboard.press(k);counts.keys++;};
  const fill=async()=>{await node('draft').fill(words);counts.fills++;};
  const check=async(expected,draft=words)=>{
    const actual=await page.evaluate(ids=>{
      const $=id=>document.getElementById(id),texts=Object.fromEntries(ids.map(id=>[id,$(id)?.textContent??null]));
      return [texts,$('draft').value];
    },Object.keys(expected));counts.words++;
    assert.deepEqual(actual,[expected,draft],route+' '+JSON.stringify(actual));
  };
  const focus=async id=>assert.equal(await page.evaluate(()=>document.activeElement.id),id);
  const measure=async(spec={},top=false)=>{
    if(top)await page.evaluate(()=>scrollTo(0,0));
    const {issues,ret}=await page.evaluate(layout,spec);counts.geometry++;
    assert.deepEqual(issues,[],route+' '+JSON.stringify(issues));return ret;
  };
  const choose=async id=>{if(!pair)await click('show'+id);};
  const proof=async(line,version)=>{
    await click('proof');await check({oldAnswer:old,excerpt:line,proofVersion:'北岸海报 · '+version,accept:null});
    assert(!(await node('main').innerText()).includes('别把这一行'));await measure();await key('Escape');await focus('proof');
  };
  const pre=async(p,n)=>{
    await check({savedP:p,savedL:lamp(n),accept:'采用所选'});await focus('decision');
    const diff=await node('diff').innerText();assert(diff.startsWith('若采用：')&&diff.endsWith(waiting(n)));
  };
  const post=async(p,n)=>{
    await check({savedP:p,savedL:lamp(n),oldAnswer:old,line,accept:null,choice:'案头读回'});
    const diff=await node('diff').innerText();assert(!diff.startsWith('若采用：')&&diff.endsWith(waiting(n)));
    await measure();
  };
  const reset=async k=>{
    await click('redo');await key('Escape');await check({redo:'换信重演 · 将清空本页'});
    await click('redo');await click('case'+k);await check({quote:mails[k]},'');await fill();
  };
  await page.goto(uri);counts.loads++;
  await page.evaluate(n=>document.documentElement.style.fontSize=n+'px',font);
  assert.equal(await page.evaluate(()=>matchMedia('(forced-colors: active)').matches),forced);
  await click(theme);await measure();await fill();await click('readMail');await check({quote:mails.B});await click('return');await focus('readMail');
  await click(mode,true);await check({oldP:'案头 第二版 · '+P,candidateP:Q,quote:mails.B,review:null});
  const first=await measure({poster:['quote','oldP','candidateP','pickP'],...(pair?{both:['quote','oldP','candidateP','pickP','oldL','candidateL','pickL'],compact:['quote','relation']}: {})},true);
  await proof(Q,'试印，非案头');await choose('L');
  const second=await measure({lamp:['quote','oldL','candidateL','pickL']},true);
  for(const n of [8,15,12]){
    await click('gap'+n);await check({oldL:'案头 · '+base,candidateL:'试排 · '+lamp(n),timing:waiting(n),review:null});
    const bars=await page.evaluate(()=>Array.from(document.querySelectorAll('.track'),t=>{
      const rect=t.getBoundingClientRect(),b=t.querySelector('i').getBoundingClientRect(),white=t.querySelector('b').getBoundingClientRect();
      return [b.left-rect.left,b.right-rect.left,white.left-rect.left].map(x=>Math.round(x/(rect.width-1)*30+15));
    }));
    assert.deepEqual(bars,[[18,21,30],[+tips[n][0],+tips[n][1],40]]);
  }
  await choose('S');await check({line});await measure();await key('Escape');await focus('draft');
  await click('liveCopy');await post(P,0);await click('home');
  const before=counts.pointer+counts.dom;
  await click(mode,true);await click('pickP',true);await choose('L');await click('gap15',true);await click('pickL',true);await click('review',true);
  const toReview=counts.pointer+counts.dom-before;
  await pre(Q,15);const decision=await measure({decision:['decision'],numbers:['choice','why','finalP','finalL','diff']});
  await click('readMail');await check({quote:mails.B,accept:null});await click(themes[(themes.indexOf(theme)+1)%3]);await click('return');
  await check({savedP:Q,savedL:lamp(15)});await click(theme);await key('Escape');await focus('review');
  await click('swap');await check({chosen:'海报和灯光单 · 提前 15 分'});await click('swap');await check({chosen:'海报和灯光单 · 提前 15 分'});
  await click('review');await click('cancel');await focus('draft');await click('liveCopy');await post(P,0);await click('home');
  for(const n of [8,12,15]){
    if(n!==8)await reset('B');
    await click(mode);if(n!==8)await click('pickP');await choose('L');await click('gap'+n);if(n!==12)await click('pickL');
    await click('review');await pre(n===8?P:Q,n===12?0:n);await proof(n===8?P:Q,n===8?'第二版':'试印，非案头');
    await click('accept',true);await post(n===8?P:Q,n===12?0:n);
    if(n!==15){
      await click('again');await click(n===8?'pickP':'pickL');await click('review');await pre(Q,n);await click('accept');await post(Q,n);
    }
    await proof(Q,'第三版 · 按乙');await click('again');await check({pickP:null,pickL:null,review:null});await click('cancel');
  }
  await reset('B');await click(mode);await click('pickP');await choose('L');await click('gap8');await click('pickL');await click('review');
  await click('race',true);await check({oldP:'案头 第三版 · 手改 · '+M,review:null,accept:null,pickP:null,chosen:'尚未选择'});await measure();
  await proof(M,'第三版 · 手改');await choose('L');await check({oldL:'案头 · '+base,candidateL:'试排 · '+lamp(8)});
  await click('pickL');await click('review');await pre(M,8);await click('accept');await post(M,8);await click('home');
  // Once a lighting sheet is adopted, a later poster conflict cannot invite re-selection.
  await reset('B');await click(mode);await choose('L');await click('gap8');await click('pickL');await click('review');await click('accept');await post(P,8);
  await click('again');await click('pickP');await click('review');await pre(Q,8);await click('race',true);
  await check({conflict:'另一窗口把海报第二版手改为第三版，不能自动接回。旧预览作废，所选已清空。已采用的灯光单照旧，提前 8 分。不再有可替换的项。',
    chosen:'没有可替换的项',oldP:'案头 第三版 · 手改 · '+M,pickP:null,pickL:null,review:null,accept:null});await measure();
  await choose('L');await check({oldL:'案头 · '+lamp(8),candidateL:null,pickL:null,gap12:null});
  await click('cancel');await click('liveCopy');await post(M,8);await click('home');
  for(const k of ['C','D']){
    await reset(k);await click(mode);await check({quote:mails[k],candidateP:P,pickP:null,pickL:null,review:null,race:null});
    await proof(P,'第二版');await choose('L');await check({oldL:'案头 · '+base,candidateL:null,pickL:null,gap8:null});await measure();
    await choose('S');await check({line});await click('swap');await check({quote:mails[k],pickP:null,pickL:null,review:null});
    await click('cancel');await click('liveCopy');await check({savedP:P,savedL:base,line,oldAnswer:old});await click('home');
  }
  await reset('B');await click(mode);await click('pickP');await click('review');await key('Tab');await focus('back');await key('Enter');await focus('review');
  await key('Escape');await focus('draft');await check({quote:mails.B});
  if(width===390){
    const {cases,presses}=await page.evaluate(matrix,mode),unique=new Set();
    for(const [s,n,actual] of cases){
      assert.deepEqual(actual,[s==='M-L'?M:s.includes('P')?Q:P,lamp(s.includes('L')?n:0),line,old]);
      if(!s.includes('-'))unique.add(JSON.stringify(actual));
    }
    assert.equal(unique.size,8);assert.equal(cases.length,21);matrices.push({route,cases:cases.length,unique:unique.size,presses});
  }
  const record={route,mode,forced,poster:first.poster,lamp:second.lamp,pair:pair?first.both:first.poster+second.lamp,
    pairFit:pair?first.bothFit:0,compactFit:pair?first.compactFit:null,toReview,...decision};
  console.log(JSON.stringify(record));results.push(record);await c.close();
}
(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN,headless:true,args:['--no-sandbox','--disable-gpu','--disable-background-networking']});
  try{
    console.log(process.version,require('playwright-core/package.json').version,browser.version());
    for(const v of views)for(const t of themes)for(const m of ['together','single'])await run(browser,v,t,m);
    assert.deepEqual(errors,[]);
    for(const f of [false,true])for(const mode of ['together','single']){
      const rows=results.filter(r=>r.forced===f&&r.mode===mode),totals={};
      for(const k of ['poster','lamp','pair','pairFit','compactFit','toReview','decision','decisionFit','numbersFit']){
        if(rows[0][k]!==null)totals[k]=rows.reduce((sum,r)=>sum+r[k],0);
      }
      console.log(JSON.stringify({forced:f,mode,rows:rows.length,totals}));
    }
    console.log(JSON.stringify({counts,matrices,errors}));
  }finally{await browser.close();}
})().catch(e=>{console.error(route,e);process.exitCode=1;});
