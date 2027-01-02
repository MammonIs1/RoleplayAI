'use strict';
// Drive the actual self-contained sheet. No server, no injected application state.
const fs=require('node:fs');
const path=require('node:path');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const {chromium}=require('playwright-core');
const url=pathToFileURL(path.join(__dirname,'night-mail.html')).href;
const brief=fs.readFileSync(path.join(__dirname,'brief.md'),'utf8');
const compact=s=>s.replace(/\s+/g,'');
const initial='想告诉阿澄，我会在灯下等。';
const trip={early:['6 月 8 日','16 班','20:10','20:40','改时'],
            closed:['6 月 8 日','17 班','21:10','不开船','停航'],
            extra:['6 月 9 日','17 加班','无','00:10','替代 17 班']};
const original=brief.split('\n').filter(s=>s.startsWith('>')).map(s=>s.slice(1)).join('');
const note=brief.match(/表外补记（同单）：\*\*(.*?)\*\*/)[1];
for(const row of Object.values(trip))assert(brief.includes('| '+row.join(' | ')+' |'));
assert(brief.includes(initial));
const widths=[[390,844,18],[320,568,24],[640,360,20],[912,760,18]];
const looks=['day','night','press'];
const results=[],errors=[];
let current='',local=0,clicks=0,checks=0;

// CSS-pixel availability, not perceived legibility. Test occupied line boxes as well as controls.
function geometry(){
  const $=s=>document.querySelector(s),pane=$('#view'),v=pane.getBoundingClientRect();
  const rect=s=>$(s).getBoundingClientRect();
  const visible=s=>!!$(s)&&$(s).getClientRects().length>0;
  const fits=s=>visible(s)&&rect(s).top>=v.top-1&&rect(s).bottom<=v.bottom+1;
  const bad=[];
  for(const e of document.querySelectorAll('button,textarea')){
    if(!e.getClientRects().length)continue;
    const r=e.getBoundingClientRect();
    if(r.height<47.95||r.width<47.95||r.left<-.5||r.right>innerWidth+.5)bad.push(e.id+':'+e.textContent);
  }
  for(const e of document.querySelectorAll('#mast,#app,#leaf,#view,#dock,#choose,.row,.jump')){
    if(e.scrollWidth>e.clientWidth+1)bad.push(e.id+' width '+e.scrollWidth+'>'+e.clientWidth);
  }
  const w=document.createTreeWalker($('#app'),NodeFilter.SHOW_TEXT),r=document.createRange();
  while(w.nextNode()){
    const t=w.currentNode;if(!t.textContent.trim()||t.parentElement.closest('textarea'))continue;
    r.selectNodeContents(t);
    for(const a of r.getClientRects())if(a.left<-1||a.right>innerWidth+1)bad.push('text '+t.textContent.trim().slice(0,22));
  }
  if(v.height<90||v.bottom>innerHeight+.5||rect('#mast').bottom>v.top+1)bad.push('pane '+JSON.stringify(v));
  if(visible('#draft')&&(rect('#draft').bottom>innerHeight+.5||rect('#draft').top<v.bottom-1))bad.push('draft hidden');
  const stats={bad,pane:Math.round(v.height),draft:visible('#draft'),mode:document.body.dataset.mode,look:document.body.dataset.look,
    font:parseFloat(getComputedStyle($('#answer')).fontSize),line:fits('#chain'),
    runs:visible('#chain')?Math.max(0,Math.ceil((rect('#chain').bottom-v.bottom)/v.height)):0,
    sheetRuns:visible('#sheet')?Math.max(0,Math.ceil((rect('#sheet').bottom-v.bottom)/v.height)):0,
    index:visible('#choose')&&fits('#choose'),
    choice:fits('#choose')&&fits('#chain'),withLinks:fits('#chain')&&fits('#chain+.jump'),
    both:fits('#port-extra')&&fits('#note'),sheet:fits('#sheet'),
    height:visible('#sheet')?Math.round(rect('#sheet').height):null};
  return stats;
}
async function trial(p,look,mode,width,height,size,selection){
  current=[look,mode,width,selection?'range':'caret'].join('/');
  const where=s=>p.locator(s);
  const see=async(s,parts)=>{
    const t=compact(await where(s).innerText());
    for(const v of parts)assert(t.includes(compact(v)),`${s}: ${v} absent from ${t}`);
  };
  const state=async()=>{
    const g=await p.evaluate(geometry);checks++;
    assert.deepEqual(g.bad,[]);return g;
  };
  async function hit(selector){
    await where(selector).click();clicks++;
  }
  const checkEditor=async(expected,a,b,focus=false)=>{
    assert.deepEqual(await where('#draft').evaluate(e=>[e.value,e.selectionStart,e.selectionEnd]),[expected,a,b]);
    if(focus)assert(await where('#draft').evaluate(e=>document.activeElement===e));
  };
  const visibleAnchor=async id=>{
    const pos=await p.evaluate(id=>{
      const a=document.getElementById(id),b=document.getElementById('view').getBoundingClientRect(),r=a.getBoundingClientRect();
      return [document.activeElement===a,r.top-b.top,b.bottom-r.top];
    },id);
    assert(pos[0]&&pos[1]>=-1&&pos[2]>=30,`${id} not reached ${pos}`);
  };
  async function evidence(){
    assert.equal(compact(await where('blockquote').innerText()),compact(original));
    assert.equal(await where('.row').count(),3);
    await see('#sheet',['港口当地时间','按开船日','6月8日18:40出单']);
    for(const [key,row] of Object.entries(trip)){
      const r=where('#port-'+key);
      assert.equal(compact(await r.locator('h3').innerText()),compact(row[0]+row[1]));
      assert.deepEqual(await r.locator('dt').allInnerTexts(),['原定','改后','说明']);
      assert.deepEqual(await r.locator('dd').allInnerTexts(),row.slice(2));
    }
    assert.equal(await where('#note p').innerText(),note);
    await see('#sum',['倒推','非原文','6月9日00:10开船','15分钟','6月8日23:55止检','须在此前到西堤','余票未确认']);
  }
  async function older(){
    await hit('#version');
    await see('#info',['仅回看1版','白沙/远帆']);
    await see('#answer',['仅回看','6月8日21:10的北渡17班','没有改班单和补记','当前回答仍为第2版','下问去处不变']);
    assert.equal(await where('#sheet,#sum,#note,#check,.current,mark').count(),0);
    assert(!/(23:55|00:10|西堤|15\s*分钟|20:40)/.test(await where('#leaf').innerText()));
    assert.equal(compact(await where('blockquote').innerText()),compact(original));
    await state();await hit('#version');await see('#info',['当前2版','青屿/灯塔']);
  }
  await p.setViewportSize({width,height});await p.goto(url);
  await hit('#look');await hit(`dialog [data-look=${look}]`);
  if(size===24)await hit('[data-size="24"]');
  await hit('#done');
  // Landscape includes an intermediate browser text setting outside the two quick choices.
  if(size===20)await p.evaluate(()=>document.documentElement.style.fontSize='20px');
  await see('#title',['夜航来信','第6问']);await see('#info',['当前2版','青屿/灯塔']);
  await see('#dock',['下问拟用松港/岛台','草稿','不发送']);
  await see('#question',['你阿澄还在等我。哪班能走，几点前到？']);
  await see('#answer',['北渡17班已停航','16班改到当日20:40','6月9日00:10的17加班','按补记倒推','6月8日23:55截止检票','在这之前到西堤','余票未确认']);
  await evidence();const start=await state();assert.equal(start.font,size);assert.equal(start.look,look);
  const a=initial.indexOf('灯')+(selection?0:1),b=selection?a+2:a;
  await where('#draft').focus();await p.keyboard.press('Home');
  await p.keyboard.press('Control+Home');
  for(let i=0;i<a;i++)await p.keyboard.press('ArrowRight');
  if(selection)for(let i=a;i<b;i++)await p.keyboard.press('Shift+ArrowRight');
  await checkEditor(initial,a,b,true);
  const from=clicks;
  await older();await checkEditor(initial,a,b);
  await hit(`.actions [data-do=${mode}] >> nth=0`);
  const opened=await state();assert.equal(opened.mode,mode);assert.equal(opened.draft,mode==='inline');
  assert.equal(opened.font,size);await visibleAnchor('check');await evidence();
  let chain,table,pair,picks=0;
  for(const [key,row] of Object.entries(trip)){
    await hit(`[data-trip=${key}]`);const g=await state();if(!g.index)picks++;
    assert.equal(g.font,size);assert.equal(await where('.row.current').getAttribute('data-key'),key);
    await see('#chain',[row[0],row[1],row[4],'原定'+row[2],'改后'+row[3]]);
    if(key==='early'){
      await see('#chain',['未提供']);assert(!/15\s*分钟|西堤/.test(await where('#chain').innerText()));
    }else if(key==='closed')await see('#chain',['原班停航','不是延后']);
    else{
      await see('#chain',['00:10开船','15分钟','改到西堤','倒推','6月8日23:55止检','须在此前到西堤','余票未确认']);
      chain=g;
    }
    await hit(`[data-to="port-${key}"]`);await visibleAnchor('port-'+key);
    if(key==='extra')pair=await state();
    await hit('#recheck');await visibleAnchor('check');
    if(key==='closed'){
      await hit('#check .jump:first-of-type [data-to=letter]');await visibleAnchor('letter');
      await see('#letter mark',['21:10']);await hit('#recheck');
    }
  }
  await hit('[data-to=sheet]');await visibleAnchor('sheet');table=await state();
  await hit('#recheck');await hit('#check .jump:first-of-type [data-to=note]');await visibleAnchor('note');
  await older();await visibleAnchor('note');await evidence();
  assert.equal(await where('.row.current').getAttribute('data-key'),'extra');
  await hit('#recheck');await hit('[data-to=sum]');await visibleAnchor('sum');
  await hit('#resume');await checkEditor(initial,a,b,true);await p.keyboard.insertText('微');
  const changed=initial.slice(0,a)+'微'+initial.slice(b);
  await checkEditor(changed,a+1,a+1,true);
  await see('#dock',['松港/岛台','不发送']);assert.equal(await where('#question p').count(),2);
  assert.equal((await state()).mode,'chat');
  const actions=clicks-from;
  if(selection){
    // New edits, responsive reflow and switching surfaces must not revive the old selection.
    await hit(`.actions [data-do=${mode}] >> nth=0`);await hit('[data-trip=extra]');
    await hit('#check .jump:first-of-type [data-to=note]');
    await hit('#look');const other=looks[(looks.indexOf(look)+1)%3];
    await hit(`dialog [data-look=${other}]`);await hit('[data-size="24"]');await hit('#done');
    await p.setViewportSize({width:320,height:568});assert.equal((await state()).look,other);
    await hit('#swap');assert.equal((await state()).mode,mode==='inline'?'page':'inline');
    await visibleAnchor('note');assert.equal(await where('.row.current').getAttribute('data-key'),'extra');
    if(mode==='inline')await hit('#swap');
    await where('#draft').focus();await p.keyboard.insertText('光');
    await hit('#close');await checkEditor(changed.slice(0,a+1)+'光'+changed.slice(a+1),a+2,a+2);
    await hit('.actions [data-do=page] >> nth=0');await hit('#version');
    await p.keyboard.press('Escape');await where('#check').waitFor();
    await p.goBack();await where('body[data-mode="chat"]').waitFor();
    await checkEditor(changed.slice(0,a+1)+'光'+changed.slice(a+1),a+2,a+2);
  }
  results.push({look,mode,width,height,size,selection,actions,room:chain.pane,chain:chain.line,choice:chain.choice,
    plusLinks:chain.withLinks,pair:pair.both,sheet:table.sheet,tableHeight:table.height,
    beyond:chain.runs,tableBeyond:table.sheetRuns,moved:picks});
}

(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN,args:['--disable-gpu','--disable-background-networking']});
  try{
    const p=await browser.newPage({offline:true,reducedMotion:'reduce',serviceWorkers:'block'});
    p.setDefaultTimeout(3200);
    p.on('request',req=>{if(req.url()===url)local++;else errors.push('unexpected request');});
    p.on('pageerror',e=>errors.push(String(e)));
    await p.route('**/*',r=>r.request().url()===url?r.continue():r.abort());
    for(const [w,h,size] of widths)for(const look of looks)for(const mode of ['inline','page'])
      for(const selection of [true,false])await trial(p,look,mode,w,h,size,selection);
    assert.equal(results.length,48);
    for(let i=0;i<results.length;i+=2){
      assert.deepEqual({...results[i],selection:false},results[i+1]);
      assert.equal(results[i].actions,results[i^2].actions);
    }
    const faults=['missing','duplicate','negation','unit','date','old'];
    for(const fault of faults){
      current='mutate:'+fault;await p.goto(url);await p.locator('.actions [data-do=page]').first().click();
      await p.locator('[data-trip=extra]').click();if(fault==='old')await p.locator('#version').click();
      await p.evaluate(f=>{
        const $=s=>document.querySelector(s);
        if(f==='missing')$('#note').remove();
        if(f==='duplicate')$('#note').after($('#note').cloneNode(true));
        if(f==='negation')$('#port-closed dd:nth-of-type(1)').parentNode.nextElementSibling.querySelector('dd').textContent='开船';
        if(f==='unit')$('#note p').textContent=$('#note p').textContent.replace('分钟','小时');
        if(f==='date')$('#port-extra h3 span').textContent='6 月 8 日';
        if(f==='old')$('blockquote').textContent='另一封信';
      },fault);
      await p.locator(fault==='old'?'#version':'#check .jump:first-of-type [data-to=note]').click();
      await p.locator('[role=alert]').waitFor();assert.equal(await p.locator('#sheet,#letter,#chain,mark').count(),0);
      await p.locator('#recover').click();assert.equal(await p.locator('#draft').inputValue(),initial);
    }
    assert.deepEqual(errors,[]);assert.equal(local,54);
    console.log(JSON.stringify({browser:browser.version(),local,errors,checks,clicks,results,faults}));
  }finally{await browser.close();}
})().catch(e=>{console.error('FAIL',current,errors,e);process.exitCode=1;});
