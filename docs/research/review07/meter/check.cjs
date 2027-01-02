'use strict';
// No server, user data, application state injection or remote requests.
const fs=require('node:fs'),path=require('node:path'),{pathToFileURL}=require('node:url');
const assert=require('node:assert/strict');
const {chromium}=require('playwright-core');
const url=pathToFileURL(path.join(__dirname,'meter.html')).href;
const brief=fs.readFileSync(path.join(__dirname,'brief.md'),'utf8');
const source=brief.split('\n').filter(s=>/^\| [^ |]+ \| \d+ \|/.test(s)).map(s=>s.split('|').slice(1,-1).map(v=>v.trim()));
assert.equal(source.length,6);
const names=source.map(r=>r[0]),ids=['hall','small','studio','gate','light','wing'];
assert.deepEqual(names,['礼堂','小厅','排练厅','门厅','灯桥','侧台']);
const views=[[390,844,18],[320,568,24],[640,360,20],[912,760,18]];
const skins=['day','night','press'],modes=['table','plot'];
const compact=s=>s.replace(/\s/g,'');
let load=0,actions=0,physical=0,states=0,caseId='';
const errors=[],results=[],more=[];
const expectedDraft='下周五，也记上时长。';
const phrase='礼堂从 12 度降到 9 度，平均每小时也少了。';
assert(brief.includes(phrase));
function geometry(){
  const $=s=>document.querySelector(s),all=s=>Array.from(document.querySelectorAll(s));
  const box=e=>e.getBoundingClientRect();
  const fits=e=>e&&e.getClientRects().length&&box(e).top>=-1&&box(e).bottom<=innerHeight+1;
  const issues=[];
  if(document.documentElement.scrollWidth>innerWidth+1)issues.push('document width');
  for(const e of all('button,input,textarea')){
    const b=box(e);
    if(b.width<47.9||b.height<47.9||b.left<-.5||b.right>innerWidth+.5)issues.push(e.id+' '+[b.width,b.height,b.left,b.right]);
  }
  const walk=document.createTreeWalker($('body'),NodeFilter.SHOW_TEXT),r=document.createRange();
  while(walk.nextNode()){
    const t=walk.currentNode;if(!t.nodeValue.trim()||t.parentElement.closest('style,script,textarea,#announce'))continue;
    r.selectNodeContents(t);
    for(const b of r.getClientRects())if(b.left<-1||b.right>innerWidth+1)issues.push('text '+t.nodeValue.slice(0,20));
  }
  const rows=all('article'),total=$('#items'),audit=$('#audit'),prev=$('#preview');
  const count=rows.filter(fits).length;
  const font=all('.measure td,.tiny p,.numbers,.span').filter(e=>e.getClientRects().length).map(e=>parseFloat(getComputedStyle(e).fontSize));
  const cost=e=>Math.max(0,Math.ceil((box(e).bottom-innerHeight-1)/(innerHeight/2)));
  return {issues,count,font:[...new Set(font)],toEnd:total?cost(total):null,toSummary:total?cost($('#summary')):null,
    height:total?Math.round(box(total).height):null,top:total?Math.round(box($('#overview')).top):null,
    audit:!!fits(audit),auditHeight:audit?Math.round(box(audit).height):null,preview:!!(fits(prev)&&fits($('#use'))),
    candidateAndCancel:!!(fits(prev)&&fits($('#use'))&&fits($('#discard'))),candidateAndBefore:!!(fits(prev)&&fits($('#discard'))&&fits($('#use'))&&fits($('#before'))),
    rev:$('#rev')?.textContent};
}
async function run(page,skin,mode,view,extra=false){
  const [width,height,size]=view;
  caseId=[skin,mode,...view,extra?'forced':'normal'].join('/');
  await page.setViewportSize({width,height});
  await page.emulateMedia({forcedColors:extra?'active':'none',reducedMotion:'reduce'});
  await page.goto(url);load++;
  await page.evaluate(size=>document.documentElement.style.fontSize=size+'px',size);
  const at=id=>page.locator('#'+id);
  const hit=async(id,real=false)=>{
    if(real){await at(id).click();physical++;}
    else await at(id).evaluate(e=>{if(!e.getClientRects().length||e.disabled)throw Error(e.id+' inactive');e.click();});
    actions++;
  };
  const txt=async id=>compact(await at(id).innerText());
  const see=async(id,...parts)=>{const t=await txt(id);for(const v of parts)assert(t.includes(compact(v)),`${caseId} ${id}: ${v} not in ${t}`);};
  const geo=async(phase)=>{
    const g=await page.evaluate(geometry);states++;
    assert.deepEqual(g.issues,[],`${caseId}: ${phase}: ${g.issues.join(', ')}`);
    if(g.font.length)assert.deepEqual(g.font,[size]);
    assert(!/NaN|Infinity|undefined|%/.test(await txt('sheet')));return g;
  };
  const input=async s=>{await at('minutes').fill(s);actions++;};
  const draft=async()=>assert.equal(await at('draft').inputValue(),expectedDraft);
  const noUse=async()=>assert.equal(await at('use').count(),0,'unexpected adoption');
  const verify=async(minutes,kind,version,filtered=false)=>{
    await see('rev',`第${version}版`);
    assert.equal(compact(await page.locator('blockquote p').innerText()),compact(phrase));
    const rising=minutes!==null&&minutes<90;
    assert.equal(await txt('found'),(rising?`礼堂（${kind}）、`:'')+'排练厅');
    assert.equal(await txt('except'),(minutes===null?'缺时：礼堂。':'')+`范围变：侧台。其余${minutes!==null&&!rising?4:3}处不符合。`);
    if(minutes!==null)await see('basis',kind,`${minutes}分钟`);else assert.equal(await at('basis').count(),0);
    const visible=filtered?(rising?[0,2]:[2]):[0,1,2,3,4,5];
    const actual=await page.locator('.venue').evaluateAll(rs=>rs.map(e=>({id:e.id,head:e.querySelector('h3').innerText,
      text:e.innerText,judge:e.querySelector('.judgment').innerText,rows:[...e.querySelectorAll('tbody tr')].map(row=>[...row.cells].map(x=>x.innerText)),
      wide:e.querySelector('table')?.getClientRects().length>0,lanes:[...e.querySelectorAll('.lane')].map(l=>({
        range:l.querySelector('.axis').innerText,read:l.querySelector('.numbers').innerText,points:[...l.querySelectorAll('i')].map(x=>[x.className,x.getBoundingClientRect().width,parseFloat(getComputedStyle(x.parentElement).width)-2])}))})));
    assert.deepEqual(actual.map(a=>a.id),visible.map(i=>'row-'+ids[i]));
    for(const [j,i] of visible.entries()){
      const a=actual[j], [name,q1,t1,q2,m,meter]=source[i];
      const t2=i===0?minutes:Number(m),r1=Number(q1)*60/Number(t1),r2=t2===null?null:Number(q2)*60/t2;
      const v2=t2===null?'缺时':String(Number(r2.toFixed(3)));
      assert(a.head.includes(name));assert(compact(a.text).includes(compact(meter)));
      assert.equal(compact(a.judge),compact([
        minutes===null?'总量少，缺本周时长':kind+' · 总量少，每小时'+(rising?'多':minutes===90?'持平':'少'),
        '总量少，每小时少','总量少，每小时多','本周实读 0 · 总量少，每小时少','上周实读 0 · 总量多，每小时多','范围变，不可比'][i]));
      if(mode==='table'){
        assert.equal(a.lanes.length,0);
        if(a.wide)assert.deepEqual(a.rows.map(row=>row.map(x=>x.replace(/^约/,''))),[['上周',q1,t1,String(r1)],['本周',q2,t2===null?'未记':String(t2),v2]]);
        else{
          const t=compact(a.text).replaceAll('约','');assert(t.includes(`上周：${q1}度，${t1}分钟，每小时${r1}度`));
          assert(t.includes(`本周：${q2}度，`+(t2===null?'分钟未记，每小时缺时':`${t2}分钟，每小时${v2}度`)));
        }
      }else{
        assert.equal(a.rows.length,0);assert.equal(a.lanes.length,2);
        assert(compact(a.text).includes(`分钟：上${t1}本${t2===null?'未记':t2}`));
        const caps=[12,Math.max(12,minutes===null?0:Math.ceil(90/minutes)*6)];
        for(let k=0;k<2;k++){
          const l=a.lanes[k],nums=k?[r1,r2]:[Number(q1),Number(q2)];
          assert.equal(compact(l.range),['度','度/时'][k]+'0–'+caps[k]);
          assert.equal(compact(l.read).replaceAll('约',''),`上${nums[0]}本${k?v2:q2}`);
          assert.deepEqual(l.points.map(p=>p[0]),nums[1]===null?['was']:['was','now']);
          l.points.forEach(([,w,span],ix)=>assert(Math.abs(w-span*nums[ix]/caps[k])<.12,`${caseId}: ${name} ${w} / ${span}`));
        }
      }
    }
    await draft();
  };
  if(skin!=='day')await hit(skin,true);if(mode!=='table')await hit(mode,true);
  assert.equal(await page.locator('body').getAttribute('data-skin'),skin);
  await at('draft').fill(expectedDraft);actions++;
  await page.evaluate(()=>window.scrollTo(0,0));
  await verify(null,'',1);const first=await geo('start');
  await hit('first',true);const overview=await geo('overview');assert(Math.abs(overview.top)<=1);
  await hit('filter',true);await verify(null,'',1,true);await geo('filtered');await hit('filter');
  await hit('go-hall',true);const audit=await geo('detail');await see('audit','礼堂','东1','12×60÷120=6','缺本周时长');
  await hit('slips',true);await geo('both');await hit('current',true);await see('preview','14:00至15:00','还没采用','9×60÷60=9');
  const preview=await geo('preview');await see('before','第1版','未记');await hit('old',true);await noUse();await see('preview','不能补本周');
  await page.keyboard.press('Escape');actions++;await see('audit','第1版','原表未记时长');
  await hit('manual',true);await geo('manual');await input('60');await hit('try',true);await see('preview','假设60分钟','非单据');
  await input('0');await noUse();await hit('try');await noUse();await hit('cancel',true);await see('audit','第1版');
  await hit('manual');await input('60');await hit('try');await hit('use',true);await see('audit','手填假设','第2版');await geo('adopted');
  await hit('keep',true);const snapshot=await txt('paper');assert(snapshot.includes('手填假设，非单据。'));await geo('proof');
  await see('paper',['晴昼','蓝夜','画报'][skins.indexOf(skin)],mode==='table'?'数表':'量图');
  await hit('fromProof');await hit('back');await verify(60,'手填假设',2);await hit('filter');await verify(60,'手填假设',2,true);
  await hit('go-hall');await hit('slips');await hit('current');await see('before','第2版','手填假设60分钟');await hit('use',true);await see('audit','第3版','本周单');
  await hit('keep');await see('paper','本周五','14:00至15:00','按60分钟');const slip=await txt('paper');assert(!slip.includes('手填'));
  await hit('read-0');await see('age','旧清样');assert.equal(await txt('paper'),snapshot);
  await hit('fromProof');await hit('back');await verify(60,'本周单',3,true);
  await hit('inspect');await hit('manual');await input('90');await hit('try');await see('preview','持平');await see('before','第3版','本周单60分钟');await hit('use');
  await hit('done');await verify(90,'手填假设',4,true);await hit('filter');await verify(90,'手填假设',4);
  await hit('proofs');await see('age','旧清样');assert.equal(await txt('paper'),slip);await hit('read-0');assert.equal(await txt('paper'),snapshot);
  await hit('returnWork');await hit('manual');await input('120');await hit('try');await hit('use');await hit('back');await verify(120,'手填假设',5);
  await hit('inspect');await hit('reset');await hit('discard');await see('audit','第5版','4.5');await hit('reset');await hit('use');await hit('back');await verify(null,'',6);
  for(const id of ids.slice(1)){
    await hit('go-'+id);await geo(id);assert.equal(await page.locator('#slips,#manual,#reset,#keep,#use').count(),0);await hit('done');
    assert.equal(await page.evaluate(()=>document.activeElement.id),'go-'+id);
  }
  if(extra||width===390){
    await hit('inspect');await hit('manual');
    for(const s of ['','0','-2','481','1.5','3e1',' 60','060','一','<b>']){await input(s);await hit('try');await noUse();await see('preview','整数分钟');}
    await input('60');await hit('try');await hit(skins[(skins.indexOf(skin)+1)%skins.length],true);await noUse();assert.equal(await at('minutes').inputValue(),'60');
    await hit(skin);await hit('try');await input('');await noUse();await hit('discard');await hit('done');await verify(null,'',6);
    let v=6;
    for(const m of [1,89,91,480]){
      await hit('inspect');await hit('manual');await input(String(m));await hit('try');await hit('use');await hit('back');
      await verify(m,'手填假设',++v);await geo('edge '+m);
    }
    await hit(mode==='table'?'plot':'table');await hit(mode);await verify(480,'手填假设',10);
    await hit('proofs');await hit('read-0');await hit(skins[(skins.indexOf(skin)+1)%skins.length]);assert.equal(await txt('paper'),snapshot);
    await hit('returnWork');await hit('reset');await hit(skin);await noUse();await hit('renew');await hit('use');await see('audit','第11版','未记');
    await page.reload();load++;assert.equal(await at('draft').inputValue(),'');await see('rev','第1版');await see('proofs','清样0');
  }
  const result={skin,mode,width,height,size,start:first.count,toEnd:first.toEnd,toSummary:first.toSummary,
    overview:overview.count,heightRows:overview.height,sweep:overview.toEnd,audit:audit.audit,hAudit:audit.auditHeight,preview:preview.preview,cancel:preview.candidateAndCancel,prior:preview.candidateAndBefore};
  (extra?more:results).push(result);
}
function totals(rows){
  const sum=k=>rows.reduce((a,b)=>a+Number(b[k]),0);
  return Object.fromEntries(['start','toEnd','toSummary','overview','heightRows','sweep','audit','hAudit','preview','cancel','prior'].map(k=>[k,sum(k)]));
}
(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN,headless:true,args:['--disable-gpu','--disable-background-networking']});
  try{
    const ctx=await browser.newContext({offline:true,serviceWorkers:'block',hasTouch:true});
    const p=await ctx.newPage();p.setDefaultTimeout(3400);
    p.on('pageerror',e=>errors.push([caseId,e.message]));
    p.on('request',r=>{if(r.url()!==url)errors.push([caseId,r.url()]);});
    for(const view of views)for(const skin of skins)for(const mode of modes)await run(p,skin,mode,view);
    for(const skin of skins)for(const mode of modes)await run(p,skin,mode,[320,568,36],true);
    const sums=Object.fromEntries(modes.map(mode=>[mode,totals(results.filter(r=>r.mode===mode))]));
    console.log(JSON.stringify({browser:browser.version(),cases:results.length,extra:more.length,load,actions,physical,states,errors,sums},null,2));
    for(const r of [...results,...more])console.log(JSON.stringify(r));
    assert.deepEqual(errors,[]);assert.equal(results.length,24);assert.equal(more.length,6);
  }finally{await browser.close();}
})().catch(e=>{console.error(caseId,errors,e);process.exitCode=1;});
