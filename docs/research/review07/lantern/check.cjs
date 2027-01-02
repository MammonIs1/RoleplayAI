'use strict';
// Offline, trusted checkout only. The expected crop table and colour samples do not call the page's test.
const {chromium}=require('playwright-core'),assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path'),{pathToFileURL}=require('node:url');
const url=pathToFileURL(path.join(__dirname,'lantern.html')).href;
const material=fs.readFileSync(path.join(__dirname,'brief.md'),'utf8');
const caption='船在红灯右边。',draft='下一班船，我还在渡口等你。';
for(const text of [caption,'返潮','暮汐','初照','雾稿','窄片','候潮','600×500','335–500'])assert(material.includes(text));
const cases=[[390,844,18],[320,568,24],[640,360,20],[912,760,18]];
const looks=['day','night','press'],modes=['mat','split'];
let checks=0,taps=0,loads=0,selects=0,here,step;
const errors=[],matrix=[],paths=[],extra=[];
// Inspect actual layout and content, including the co-presence cost AFTER using the same jump in both treatments.
function inspect(){
 const $=id=>document.getElementById(id),box=e=>e.getBoundingClientRect(),v=box($('paper')),b=id=>box($(id));
 const bad=[],ids=new Set(),buttons=[...document.querySelectorAll('button,select,textarea,input')];
 if(v.top<b('bar').bottom-.5||v.bottom>innerHeight+.5||v.height<160)bad.push('reader');
 for(const el of document.querySelectorAll('[id]')){if(ids.has(el.id))bad.push('duplicate '+el.id);ids.add(el.id)}
 for(const e of document.querySelectorAll('#paper,#leaf,#bar,.studio,.visit,.book,.chapter,.final,.controls,.choice,.work,.slate,.decision')){
  if(e.scrollWidth>e.clientWidth+1)bad.push([e.id||e.className,e.scrollWidth,e.clientWidth]);
 }
 const walker=document.createTreeWalker($('leaf'),NodeFilter.SHOW_TEXT),range=document.createRange();
 while(walker.nextNode()){
  const node=walker.currentNode;if(!node.nodeValue.trim()||node.parentElement.closest('select,textarea'))continue;
  range.selectNodeContents(node);for(const r of range.getClientRects())if(r.x<-1||r.right>innerWidth+1)bad.push(node.nodeValue.slice(0,25));
 }
 for(const [i,e] of buttons.entries()){
  const r=box(e);if(r.width<47.95||r.height<47.95||r.left<-.5||r.right>innerWidth+.5)bad.push([e.id,r.x,r.width,r.height]);
  for(const f of buttons.slice(i+1)){
   if(e.closest('#bar')!==f.closest('#bar'))continue;
   const t=box(f);if(Math.min(r.bottom,t.bottom)-Math.max(r.top,t.top)>.25&&Math.min(r.right,t.right)-Math.max(r.left,t.left)>.25)bad.push(e.id+'/'+f.id);
  }
 }
 const fits=(...ids)=>ids.every(id=>b(id).top>=v.top-.5&&b(id).bottom<=v.bottom+.5);
 const info={bad,reader:Math.round(v.height)};
 if($('scene')){
  const c=$('scene'),r=box(c),w=r.width/c.width*2;
  if(Math.abs(r.width/r.height-c.width/c.height)>.002)bad.push('distorted');
  const area=['which','quote','scene'];Object.assign(info,{kind:c.dataset.view,font:parseFloat(getComputedStyle($('quote')).fontSize),
   lamp:+(60*w).toFixed(2),boat:+(176*w).toFixed(2),frame:+(600*w).toFixed(2),
   art:fits(...area),withReason:fits(...area,'decision'),withJump:!!$('switch')&&fits(...area,'decision','switch','locate'),
   beyond:Math.max(0,Math.round(b('decision').bottom-v.bottom)),
   sameRow:Math.abs(b('adjust').top-b('which').top)<36});
 }
 if($('result'))Object.assign(info,{seen:fits('result','before','decision'),action:fits('result','before','decision','scope','confirm'),
  past:Math.max(0,Math.round(b('decision').bottom-v.bottom))});
 return info;
}
// Sample actual 2D pixels, not just CSS dimensions, check an unbroken area inside both frame edges.
function sample(c){
 const g=c.getContext('2d'),base=c.dataset.view==='mat'?+c.dataset.x:0;
 const value=(x,y)=>Array.from(g.getImageData(2*(x+base),2*y,1,1).data).slice(0,3).join(',');
 const out=[];for(const y of [70,143,192,256,349,394,466])for(const x of [28,142,197,305,399,486,561])out.push(value(x,y));
 return out;
}
function physical(){
 const c=document.getElementById('result'),g=c.getContext('2d');
 const pixel=(x,y)=>Array.from(g.getImageData(x*2,y*2,1,1).data).slice(0,3).join(',');
 return {w:c.width,h:c.height,title:[pixel(25,85),pixel(25,447)],
  old:[pixel(164,191),pixel(464,248)],back:[pixel(468,191),pixel(182,248)],ebb:[pixel(130,191),pixel(486,363)]};
}
const marks={old:['船被裁掉','船在灯右边','红灯在框外'],back:['红灯在框外','船在灯左边','船被裁掉'],ebb:['船被裁掉','船在灯右边','红灯在框外']};
const names={old:'初照',back:'返潮',ebb:'暮汐',fog:'雾稿',bit:'窄片'};
function actions(p){
 const q=id=>p.locator('#'+id);
 const hit=async id=>{step=id;await q(id).click();taps++};
 const choose=async(id,n)=>{step=id+'='+n;await q(id).selectOption(String(n));selects++};
 const read=async(id,...parts)=>{const t=await q(id).innerText();for(const word of parts)assert(t.includes(word),`${id}: ${t} missing ${word}`);return t};
 const focus=async id=>assert.equal(await p.evaluate(()=>document.activeElement.id),id);
 const check=async()=>{checks++;const x=await p.evaluate(inspect);assert.deepEqual(x.bad,[]);return x};
 const load=async([width,height,size],look)=>{
  await p.setViewportSize({width,height});await p.goto(url);await choose('look',look);await choose('size',size);await check();
 };
 const saved=()=>q('draft').evaluate(e=>[e.value,e.selectionStart,e.selectionEnd,e.selectionDirection]);
 const none=async sel=>assert.equal(await p.locator(sel).count(),0,sel);
 return {q,hit,choose,read,focus,check,load,saved,none};
}
async function sweep(p,look,mode){
 const {load,hit,q,choose,read,none,check}=actions(p);
 here=look+'/'+mode+'/matrix';await load(cases[1],look);await hit('enter1');await hit(mode);
 const good=[],unique=[];
 for(const pic of ['old','back','ebb','fog','bit']){
  await choose('pic',pic);
  if(pic==='bit'){
   await none('#crop0,#crop1,#crop2,#rail,#mat,#split,#switch,#mark,#evidence,.word');
   const ax=await q('leaf').ariaSnapshot();assert.match(ax,/仅有这一块/);assert.doesNotMatch(ax,/看整图|居中|移动框|取左|取右|手标区|整图取景|成品取横向|船在灯左边|船在灯右边/);
   await hit('other');await read('reference','只读');await hit('return');await none('#crop0,#rail,#mark,#switch');
  }else if(pic==='fog'){
   await none('#mark,#evidence,.word');await hit('switch');await read('which','整图','雾稿');await none('#mark,#evidence,.word');await hit('switch');
  }
  for(const i of pic==='bit'?[null]:[0,1,2])for(const title of ['down','up']){
   here=[look,mode,pic,i,title].join('/');
   if(i!==null)await hit('crop'+i);await hit(title);
   const prev=await q('scene').evaluate(sample);const trial=await read('decision');
   const status=await q('scene').evaluate(e=>[e.dataset.pic,e.dataset.view,e.dataset.x,e.dataset.top,e.width,e.height]);
   const mat=mode==='mat'&&pic!=='bit';
   assert.deepEqual(status,[pic,mat?'mat':'clean',i===null?'':String(i*200),title,mat?2000:1200,1000]);
   await read('which',names[pic]);await hit('proof');const geometry=await check();await read('before',caption);await none('#scene,#mark,#evidence,.word');
   assert.deepEqual(await q('result').evaluate(sample),prev,'inner picture differs in clean review');
   const text=await read('decision');assert.equal(text,trial);assert.equal((await q('before').textContent()),caption);
   const px=await p.evaluate(physical);assert.equal(px.w,1200);assert.equal(px.h,1000);
   assert.equal(px.title[title==='up'?0:1],'18,40,56');assert.notEqual(px.title[title==='up'?1:0],'18,40,56');
   const yes=i===1&&(pic==='old'||(pic==='ebb'&&title==='up'));
   if(marks[pic]){
    const obscured=pic==='ebb'&&title==='down';assert.equal(text.includes('船被题字挡住'),obscured);if(obscured&&i!==1)assert.match(text,/居中，再把题字移上/);
    if(i!==1||!obscured)assert(text.includes(marks[pic][i]),text);
    if(i===1){assert.equal(px[pic][0],'255,71,59');assert.equal(px[pic][1],obscured?'18,40,56':'255,219,137')}
    assert.equal(text.includes('两块都全'),i===1&&!obscured);assert.equal(text.includes('船在灯右边'),yes);
   }else{assert.match(text,/没有成对标记/);assert.doesNotMatch(text,/都全|船在灯|整图里|被裁掉|被题字/)}
   const allowed=await q('confirm').isEnabled();assert.equal(allowed,yes&&pic!=='old');await read('scope',allowed?'仅本页第二幅换为「暮汐」。不改原句、原件、开篇和海报。':'未换图');
   if(yes)good.push([pic,i,title]);if(allowed)unique.push([pic,i,title]);
   matrix.push({look,mode,pic,i,title,yes,allowed,geometry});await hit('tune');
  }
 }
 assert.deepEqual(good,[['old',1,'down'],['old',1,'up'],['ebb',1,'up']]);assert.deepEqual(unique,[['ebb',1,'up']]);
 await hit('quit');await read('use','初照','晚渡在下');
}
async function run(p,win,look,mode,variant){
 const {load,hit,q,choose,read,focus,check,saved,none}=actions(p),[width,height,size]=win;
 here=[look,width,mode,variant].join('/');await load(win,look);const start=taps,begin=selects;
 assert.equal(await q('sentence').textContent(),caption);assert.equal(await p.locator('#first .caption').textContent(),caption);
 const oldFirst=await q('morning').evaluate(sample),oldSecond=await q('evening').evaluate(sample);
 const k=draft.indexOf('渡口'),r=variant==='range'?[k,k+2,'backward']:[k+1,k+1,'forward'];
 await q('draft').evaluate((e,r)=>{e.focus();e.setSelectionRange(...r)},r);
 const original=await saved();assert.deepEqual(original.slice(0,3),[draft,r[0],r[1]]);if(variant==='range')assert.equal(original[3],'backward');
 await hit('enter2');await hit(mode);await choose('pic','back');await read('decision','两块都全','船在灯左边');await check();
 await choose('pic','ebb');await read('decision','被题字挡住');await hit('crop0');await read('decision','船被裁掉','被题字挡住');
 await hit('up');await read('decision','船被裁掉');await hit('crop1');await read('decision','船在灯右边');
 await hit('other');await check();await read('reference','只读');assert.deepEqual(await q('morning').evaluate(sample),oldFirst);
 const poster=await q('poster').evaluate(sample);await hit('return');await focus('other');await read('summary','暮汐','居中','晚渡在上');
 await hit('cancel');await focus('enter2');await check();assert.deepEqual(await saved(),original);
 assert.deepEqual(await q('evening').evaluate(sample),oldSecond);await read('use','初照','晚渡在下');
 await hit('enter3');await read('summary','初照','居中','晚渡在下');
 assert.equal(await q(mode).getAttribute('aria-pressed'),'true');await choose('pic','ebb');
 await hit('see');const blocked=await check();await read('decision','船被题字挡住');await hit('up');
 await hit('see');await focus('which');const data=await check();assert(Math.abs(data.font-1.05*size)<.01);
 await read('which','第二幅','暮汐','居中','晚渡在上');await read('quote',caption);
 const image=await q('scene').evaluate(sample);await hit('mark');await read('evidence','286、160、346、220','590、328、766、406');
 await hit('switch');await read('which','整图','暮汐','晚渡在上');assert.equal(await q('scene').evaluate(e=>e.width),2000);
 await hit('switch');await hit('mark');await none('.word,#evidence');assert.deepEqual(await q('scene').evaluate(sample),image);
 await hit('proof');await focus('finalTitle');const final=await check();assert(await q('confirm').isEnabled());
 assert.deepEqual(await q('result').evaluate(sample),image);assert.equal(await q('before').textContent(),caption);
 await hit('checkOther');await read('reference','只读');await check();assert.deepEqual(await q('poster').evaluate(sample),poster);
 const alt=looks[(looks.indexOf(look)+1)%3];await choose('look',alt);await hit('return2');await focus('checkOther');
 await choose('look',look);await check();assert.deepEqual(await q('result').evaluate(sample),image);
 await hit('confirm');await focus('sentence');await check();await none('#scene,#confirm,#evidence,#decision,.word');
 assert.deepEqual(await q('evening').evaluate(sample),image);assert.deepEqual(await q('morning').evaluate(sample),oldFirst);
 assert.notDeepEqual(image,oldSecond);await read('use','第二幅','暮汐','晚渡在上');await read('sentence',caption);
 assert.equal(await p.locator('#first .caption').textContent(),caption);await read('leaf','简报 2');
 await hit('elsewhere');await check();assert.deepEqual(await q('poster').evaluate(sample),poster);await read('leaf','简报 2');
 await p.setViewportSize({width:320,height:568});await choose('size',24);await choose('look',alt);await hit('return2');await focus('sentence');
 await hit('resume');await focus('draft');assert.deepEqual(await saved(),original);await check();
 await p.keyboard.insertText('岸');assert.equal((await saved())[0],draft.slice(0,r[0])+'岸'+draft.slice(r[1]));
 paths.push({here,taps:taps-start,selects:selects-begin,blocked,data,final});
}
async function more(p,look,mode){
 const {q,hit,load,choose,read,check,none}=actions(p);here=look+'/'+mode+'/extra';
 await load(cases[0],look);await hit('enter1');await hit(mode);await choose('pic','ebb');await hit('up');
 if(mode==='mat'){
  await hit('see');const r=await q('scene').boundingBox();await p.mouse.move(r.x+r.width*.5,r.y+r.height*.5);await p.mouse.down();
  await p.mouse.move(r.x+r.width*.68,r.y+r.height*.5,{steps:4});await p.mouse.up();await read('summary','取右');await read('decision','红灯在框外');
 }else{
  await q('rail').focus();await p.keyboard.press('ArrowRight');await read('summary','取右');await read('decision','红灯在框外');
 }
 await hit('crop1');await hit('mark');await hit('down');await read('decision','船被题字挡住');
 assert.equal(await p.locator('.word.loss').textContent(),'船');await hit('up');await none('.word.loss');
 await hit('proof');assert(await q('confirm').isEnabled());
 // Keep the detached control to check that it cannot apply the old, now invalid trial.
 await p.evaluate(()=>window.oldButton=document.getElementById('confirm'));await hit('tune');await hit('down');
 await p.evaluate(()=>window.oldButton.click());await read('decision','船被题字挡住');await none('#confirm');
 await hit('mark');await hit('up');await hit(mode==='mat'?'split':'mat');await check();await read('summary','暮汐','居中','晚渡在上');
 await hit('switch');await hit('other');await hit('return');await read('which','整图','暮汐','居中','晚渡在上');await hit('switch');
 await hit('proof');await hit('confirm');await read('leaf','简报 2');await hit('enter2');await hit('proof');assert(await q('confirm').isDisabled());
 await hit('tune');await choose('pic','old');await hit('proof');assert(await q('confirm').isEnabled());await hit('abandon');await read('leaf','简报 2');await read('use','暮汐');
 await hit('elsewhere');await hit('resume');await read('leaf','简报 2');extra.push(here);
}
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME_BIN,args:['--disable-gpu','--disable-background-networking']});
 try{
  const p=await b.newPage({reducedMotion:'reduce',offline:true,serviceWorkers:'block'});p.setDefaultTimeout(4500);
  p.on('pageerror',e=>errors.push(String(e)));p.on('request',r=>r.url()===url?loads++:errors.push('unexpected request'));
  await p.route('**/*',r=>r.request().url()===url?r.continue():r.abort());
  for(const look of looks)for(const mode of modes){await sweep(p,look,mode);await more(p,look,mode)}
  for(const win of cases)for(const look of looks)for(const mode of modes)for(const v of ['range','caret'])await run(p,win,look,mode,v);
  assert.equal(loads,60);assert.deepEqual(errors,[]);assert.equal(matrix.length,156);assert.equal(extra.length,6);assert.equal(paths.length,48);
  for(const x of matrix.filter(x=>x.mode==='mat')){
   const y=matrix.find(y=>y.mode==='split'&&x.look===y.look&&x.pic===y.pic&&x.i===y.i&&x.title===y.title);
   assert.deepEqual(x.geometry,y.geometry);
  }
  for(let i=0;i<paths.length;i+=2){const {here:_,...x}=paths[i],{here:__,...y}=paths[i+1];assert.deepEqual(x,y);assert.deepEqual(x.final,paths[i^2].final)}
  console.log(JSON.stringify({browser:b.version(),loads,checks,taps,selects,errors,extra,matrix,paths}));
 }finally{await b.close()}
})().catch(e=>{console.error('FAIL',here,step,errors,e);process.exitCode=1});
