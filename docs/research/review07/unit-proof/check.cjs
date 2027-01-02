'use strict';
// Run against a local file. The expected sentences do not use the page formatter.
const assert=require('node:assert/strict');
const {chromium}=require('playwright-core');
const {readFileSync}=require('node:fs');
const {join}=require('node:path');
const {pathToFileURL}=require('node:url');
const uri=pathToFileURL(join(__dirname,'unit-proof.html')).href;
const prompt=readFileSync(join(__dirname,'brief.md'),'utf8');
const original='上周 12 kWh，本周 9 kWh。',both='上周 12 度，本周 9 度。';
const old='上周 12 度，本周 9 kWh。',now='上周 12 kWh，本周 9 度。';
const price='0.80 元/kWh',code='print("9 kWh")',draft='请核一下本周的时长。';
const extra='再问一遍：9 kWh <b>不是单价</b>。\n请保留  kWh。';
const empty='原表 · 本周未记时长', hand='手填假设 · 本周 60 分钟', slip='本周单 · 60 分钟';
for(const v of [original,price,code,draft])assert(prompt.includes(v));
const text=(rev,basis,s)=>`礼堂 · 东 1 · 第 ${rev} 版\n${s}\n${basis}`;
const views=[[390,844,18],[320,568,24],[640,360,20],[912,760,18],[320,568,36,true]];
const skins=['day','night','press'];
let actions=0,pointer=0,loads=0,geometrySamples=0,checks=0,path='',errors=[],rows=[];
function layout(){
  const $=id=>document.getElementById(id),bounds=e=>e.getBoundingClientRect();
  const fits=(...ids)=>ids.every(id=>{const e=$(id);if(!e||!e.getClientRects().length)return false;
    const b=bounds(e);return b.top>=-1&&b.bottom<=innerHeight+1&&b.left>=-1&&b.right<=innerWidth+1;});
  const issues=[];
  if(document.documentElement.scrollWidth>innerWidth+1)issues.push('width');
  for(const e of document.querySelectorAll('button,input,textarea')){
    if(!e.getClientRects().length)continue;
    const b=bounds(e);
    if(b.left<-1||b.right>innerWidth+1||b.width<47.9||b.height<47.9)issues.push([e.id,b.width,b.height,b.left,b.right]);
  }
  const tw=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT),range=document.createRange();
  while(tw.nextNode()){
    const t=tw.currentNode;
    if(!t.nodeValue.trim()||t.parentElement.closest('script,style,textarea,#live'))continue;
    range.selectNodeContents(t);
    for(const r of range.getClientRects())if(r.left<-1||r.right>innerWidth+1)issues.push([t.nodeValue.slice(0,18),r.left,r.right]);
  }
  const down=(...ids)=>Math.max(0,Math.ceil((Math.max(...ids.map(id=>bounds($(id)).bottom))-innerHeight-1)/(innerHeight/2)));
  if($('read'))return {issues,y:scrollY,reading:down('read','original'),pending:down('theirs','quoteState','quote'),
    all:down('original','mine','theirs','quoteState','quote','read'),source:fits('read','original'),purpose:fits('theirs','quoteState','quote'),
    same:fits('original','mine','theirs','quoteState'),mine:fits('mine','read'),
    sourceToWho:fits('original','theirs','quoteState','quote'),sourceCost:down('original','theirs','quoteState','quote')};
  if($('check'))return {issues,ready:fits('goal','base','next','cancel','adopt'),
    pending:fits('goal','next','cancel','adopt','rest'),scan:down('goal','base','next','cancel','adopt'),top:bounds($('check')).top};
  return {issues};
}
async function inspect(browser,skin,mode,[width,height,font,forced=false]){
  path=[skin,mode,width,height,font].join('/');
  const context=await browser.newContext({viewport:{width,height},deviceScaleFactor:2,forcedColors:forced?'active':'none',reducedMotion:'reduce',offline:true});
  const p=await context.newPage();
  p.setDefaultTimeout(3500);
  p.on('pageerror',e=>errors.push([path,e.message]));
  p.on('request',r=>{if(r.url()!==uri)errors.push([path,'request',r.url().split(':')[0]]);});
  p.on('console',m=>{if(m.type()==='error')errors.push([path,'console',m.text().slice(0,130)]);});
  const node=id=>p.locator('#'+id);
  const click=async(id,real=false)=>{
    if(real){await node(id).click();pointer++;}else await node(id).evaluate(b=>b.click());
    actions++;
  };
  const type=async(id,value)=>{await node(id).fill(value);actions++;};
  const key=async(k)=>{await p.keyboard.press(k);actions++;};
  const measure=async()=>{
    const {issues,...l}=await p.evaluate(layout);geometrySamples++;assert.deepEqual(issues,[],path+' '+JSON.stringify(issues));return l;
  };
  const verify=async(expected,field=extra)=>{
    const data=await p.evaluate(ids=>{
      const $=id=>document.getElementById(id),out={};
      for(const id of ids)out[id]=$(id)?.textContent??null;
      return [out,$('draft').value];
    },Object.keys(expected));
    assert.deepEqual(data,[expected,field],path+' '+JSON.stringify(data));checks++;
  };
  const except={price,literal:code,other:original};
  const home=(mine,theirs,basis,count=0,selected=false)=>verify({...except,original,mine,theirs,basis,count:`本页已留 ${count} 份`,undoQuote:selected?'撤回拟用':null});
  const compare=async(s,r,b,q=true)=>{
    await verify({...except,before:original,after:s,when:b,origin:`礼堂 · 东 1 · 第 ${r} 版`,whole:q?text(r,b,s):null});
    assert.equal(await p.evaluate(()=>document.activeElement.id),'check');
  };
  const saved=async(list)=>{
    await click('shelf');
    const entries=await p.locator('.saved').allTextContents();assert.deepEqual(entries,list);
    await measure();await click('cancel');
  };
  await p.goto(uri);loads++;
  await p.evaluate(f=>document.documentElement.style.fontSize=f+'px',font);
  assert.equal(await p.evaluate(()=>matchMedia('(forced-colors: active)').matches),forced);
  await click(skin);await click(mode);
  await verify({...except,original,mine:original,theirs:original,basis:empty},draft);
  const start=await measure();assert.equal(start.y,0);
  await type('draft',extra);
  await click(mode);assert.equal(await p.evaluate(()=>scrollY),0);
  const first=actions;
  await click('read',true);await compare(both,1,empty,false);await verify({unchanged:original});
  const trial=await measure();await click('adopt',true);
  const easy=actions-first;
  await home(both,original,empty);
  const changed=await measure();
  await click('copy',true);await compare(both,1,empty);await measure();await click('cancel',true);
  await home(both,original,empty);assert.equal(await p.evaluate(()=>document.activeElement.id),'copy');
  await click('copy');await click('adopt');await home(both,original,empty,1);
  const second=actions;
  await click('quote',true);await compare(original,1,empty);await click('more',true);await measure();await click('now',true);
  await compare(now,1,empty);const via=await measure();await click('adopt',true);const narrow=actions-second;
  await home(both,now,empty,1,true);
  await click('undoRead');await home(original,now,empty,1,true);
  await click('read');await verify({unchanged:now});await click('more');await click('old');await compare(old,1,empty,false);
  await click('adopt');await home(old,now,empty,1,true);
  await click('quote');await compare(now,1,empty);await click('useRead');await compare(old,1,empty);
  await click('useBoth');await compare(both,1,empty);await click('useRaw');await compare(original,1,empty);
  await key('Escape');await home(old,now,empty,1,true);
  await click('undoQuote');await home(old,original,empty,1);
  await click('change');await measure();await type('manual','60');await click('assume',true);await home(original,original,hand,1);
  await click('read');await click('adopt');await click('quote');await click('useRead');await compare(both,2,hand);
  await click('adopt');await home(both,both,hand,1,true);
  await click('copy');await compare(both,2,hand);await click('adopt');await home(both,both,hand,2,true);
  await click('quote');await click('useRaw');await compare(original,2,hand);await click('switchBase');await measure();
  await click('actual',true);await home(original,original,slip,2);await verify({adopt:null});
  await click('copy');await click('useBoth');await compare(both,3,slip);await click('adopt');await home(original,original,slip,3);
  const list=[text(3,slip,both),text(2,hand,both),text(1,empty,both)];
  await saved(list);
  await click('change');await click('blank');await home(original,original,empty,3);
  await click('quote');await compare(original,4,empty);await click('adopt');await home(original,original,empty,3,true);
  await click('change');await click('cancel');await home(original,original,empty,3,true);
  assert.equal(easy,2);assert.equal(narrow,4);
  await click('read');await click('more');await click('old');await click('adopt');
  await click(mode==='from'?'to':'from');await home(old,original,empty,3,true);
  await click('quote');await compare(original,4,empty);await click('useRead');await compare(old,4,empty);await click('adopt');
  await click(mode);await home(old,old,empty,3,true);
  await click('undoRead');await home(original,old,empty,3,true);
  await click('quote');await compare(old,4,empty);await click('useRaw');await click('adopt');await home(original,original,empty,3,true);
  await saved(list);
  if(width===390||forced){
    await click('copy');await click('useRead');await click('useBoth');await click(skins[(skins.indexOf(skin)+1)%3]);
    await verify({adopt:null});await home(original,original,empty,3,true);
    await click(skin);await click('change');
    for(const bad of ['',' 60','６０','60 ','060','59','90.0','90\t','<b>60</b>']){
      await type('manual',bad);await click('assume');await verify({basis:empty,error:'只试半角 60 或 90，不带空格。这次没换稿。'});
    }
    await type('manual','90');await click('assume');await home(original,original,'手填假设 · 本周 90 分钟',3);
    await saved(list);
    await click('copy');await click('more');await click('now');await compare(now,5,'手填假设 · 本周 90 分钟');
    await key('Tab');assert.equal(await p.evaluate(()=>document.activeElement.id),'cancel');await key('Enter');
    await home(original,original,'手填假设 · 本周 90 分钟',3);
    await p.reload();loads++;await verify({basis:empty,mine:original,theirs:original,shelf:null,adopt:null},draft);
  }
  const row={path,start,trial,changed,via,easy,narrow,forced};
  console.log(JSON.stringify(row));rows.push(row);
  await context.close();
}
async function main(){
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN,headless:true,args:['--no-sandbox','--disable-gpu','--disable-background-networking']});
  console.log(process.version,require('playwright-core/package.json').version,browser.version());
  try{
    for(const view of views)for(const skin of skins)for(const mode of ['from','to'])await inspect(browser,skin,mode,view);
    assert.deepEqual(errors,[]);
    for(const forced of [false,true])for(const mode of ['from','to']){
      const set=rows.filter(r=>r.path.split('/')[1]===mode&&r.forced===forced);
      const totals={};
      for(const k of ['start','trial','changed','via'])for(const m of Object.keys(set[0][k]))totals[k+'.'+m]=set.reduce((n,r)=>n+Number(r[k][m]),0);
      console.log(JSON.stringify({mode,forced,count:set.length,totals}));
    }
    console.log(JSON.stringify({loads,actions,pointer,geometrySamples,checks,errors}));
  }finally{await browser.close();}
}
main().catch(e=>{console.error(path,errors,e);process.exitCode=1;});
