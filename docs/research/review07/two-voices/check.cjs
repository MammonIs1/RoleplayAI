'use strict';
// Exercise the offline sheet through its own controls, not a second copy of its state machine.
const {chromium}=require('playwright-core'),assert=require('node:assert/strict');
const path=require('node:path'),fs=require('node:fs'),{pathToFileURL}=require('node:url');
const url=pathToFileURL(path.join(__dirname,'two-voices.html')).href;
const brief=fs.readFileSync(path.join(__dirname,'brief.md'),'utf8');
const people={A:['北渡旅客','主线·北渡·初遇'],B:['南市渡工','另线·南市·复渡']};
const first=['只见信封。','灯还亮着吗？'],ask='下一班船呢？',answer='天亮再走。',draft='我在渡口等灯亮。';
for(const word of [...first,ask,answer,draft,'掌灯','白沙站','青屿站','青禾','东港'])assert(brief.includes(word));
const windows=[[390,844,18],[320,568,24],[640,360,20],[912,760,18]],skins=['day','night','press'];
const results=[],extra=[],errors=[];let current='',last='',loaded=0,taps=0,checks=0;
function inspect(){
 const $=s=>document.querySelector(s), rect=e=>e.getBoundingClientRect(), box=s=>rect($(s));
 const pane=$('#page'),v=rect(pane),bad=[];
 if(v.height<96||v.bottom>innerHeight+.1||box('#bar').bottom>v.top+.1)bad.push('pane');
 for(const s of ['#page','#bar','#leaf','#book','.spread','.roster','.dialogue','#setting','.print','.record','.role','.takes','.effect']){
  for(const e of document.querySelectorAll(s))if(e.scrollWidth>e.clientWidth+1)bad.push([s,e.scrollWidth,e.clientWidth]);
 }
 const ids=new Set();
 for(const e of document.querySelectorAll('[id]')){if(ids.has(e.id))bad.push('duplicate '+e.id);ids.add(e.id)}
 const controls=[...document.querySelectorAll('button,select,textarea')];
 for(const [i,e] of controls.entries()){
  const r=rect(e);if(r.width<47.9||r.height<47.9||r.x<-.1||r.right>innerWidth+.1)bad.push([e.id,r.width,r.height]);
  for(const o of controls.slice(i+1)){
   if(o.closest('#bar')!==e.closest('#bar'))continue;
   const b=rect(o);if(Math.min(r.right,b.right)-Math.max(r.left,b.left)>.5&&Math.min(r.bottom,b.bottom)-Math.max(r.top,b.top)>.5)bad.push(e.id+'/'+o.id);
  }
 }
 const w=document.createTreeWalker($('#book'),NodeFilter.SHOW_TEXT),range=document.createRange();
 while(w.nextNode()){
  const t=w.currentNode;if(!t.textContent.trim()||t.parentElement.closest('textarea,select'))continue;
  range.selectNodeContents(t);for(const a of range.getClientRects())if(a.x<-1||a.right>innerWidth+1)bad.push(t.textContent.slice(0,18));
 }
 const stats={bad};if(!$('#setting')||!$('.person'))return stats;
 const fits=(...sels)=>sels.every(s=>box(s).top>=v.top-.5&&box(s).bottom<=v.bottom+.5);
 const h=Math.max(box('#setting').bottom,box('#perform').bottom),end=Math.max(box('#setting').bottom,box('.effect').bottom);
 const art=$('.print');
 if(art){
  const svg=box('.print svg');
  for(const s of ['#figure','#envelope','ellipse.far','ellipse.near']){
   const r=box(s);if(r.left<svg.x||r.right>svg.right||r.top<svg.y||r.bottom>svg.bottom||r.width<1||r.height<1)bad.push(s+' crop');
  }
 }
 return {...stats,at:Math.round(pane.scrollTop),pane:Math.round(v.height),art:art?Math.round(rect(art).height):0,
  font:parseFloat(getComputedStyle($('#line1')).fontSize),
  places:fits('.person','#setting'),both:fits('.person','#setting','.takes'),effects:fits('.person','#setting','.takes','.effect'),
  action:fits('.person','#setting','.takes','.effect','#perform'),
  together:end-box('.person').top<=v.height+.5,past:Math.max(0,Math.round(h-v.bottom)),
  topEffects:end+pane.scrollTop<=v.bottom+.5,topAction:h+pane.scrollTop<=v.bottom+.5,
  topPast:Math.max(0,Math.round(h+pane.scrollTop-v.bottom)),
  decision:fits('#openings','.takes','.effect','#perform'),pick:fits('#openings','.takes','.effect')};
}
async function suite(p,skin,[width,height,size],mode,variant){
 const short=s=>s.replace(/\s+/g,''),q=s=>p.locator(s);
 const read=async(s,...words)=>{const text=short(await q(s).innerText());for(const word of words)assert(text.includes(word),`${s}: ${word} not in ${text}`);return text};
 const none=async s=>assert.equal(await q(s).count(),0,s);
 const noArt=()=>none('#leaf svg,#leaf img,#leaf canvas,.print,.pair');
 const focus=async id=>assert.equal(await p.evaluate(()=>document.activeElement.id),id);
 const measure=async()=>{const g=await p.evaluate(inspect);checks++;assert.deepEqual(g.bad,[]);return g};
 async function hit(id){last=id;await q('#'+id).click();taps++}
 async function set(id,value){await q('#'+id).selectOption(String(value))}
 const setRange=async(a,b,dir)=>q('#draft').evaluate((e,x)=>{e.focus();e.setSelectionRange(...x)},[a,b,dir]);
 const draftNow=async()=>q('#draft').evaluate(e=>[e.value,e.selectionStart,e.selectionEnd,e.selectionDirection]);
 const ordinary=async s=>{
  const txt=await read(s,'助手：掌灯','仅在本页，未交付。',ask);
  assert.doesNotMatch(txt,/阿芜|青禾|北渡|南市|初遇|复渡|信封|亮着|拟用|站|青屿|白沙|未记|旧答|署名/);
 };
 const checkRoom=async(id,which,old=false)=>{
  await noArt();await read('.ask p',ask);await read('.answer p',answer);await measure();
  if(id){const [part,scene]=people[id];await read('.reading header',old?'旧录':'试排',scene);await read('.opening h2','卡内开场','阿芜·'+part);
   assert.equal(short(await q('.opening p').innerText()),first[which]);
   if(old&&id==='A'){
    const txt=await read('.answer','署名未记','执行者未记','站未记');assert(!/阿芜|青禾|掌灯|青屿|白沙|旅客|渡工/.test(txt));
   }else{
    await read('.answer h2','首答署名','阿芜·'+part);await read('.answer small','助手：掌灯',old?'当次：白沙站':'拟用青屿站·未交付');
    assert(!(await read('.answer')).includes(old?'青屿':'白沙'));
   }
  }else{
   await none('.opening,#verify,.now');await ordinary('.reading');
   assert.deepEqual(await p.evaluate(()=>rows.get(route.key)),{key:'try1',kind:'试排 1',staff:'掌灯'});
  }
  if(old)await none('#draft');
 };
 current=[skin,width,mode,variant].join('/');last='entry';
 await p.setViewportSize({width,height});await p.goto(url);await set('look',skin);await set('size',size);
 await measure();for(const [id,[part,line]] of Object.entries(people))await read('#pick-'+id,'阿芜',part,line);
 if(variant==='cancel'){
  await hit('pick-A');await hit(mode);await hit('line1');await hit('switch');await noArt();
  assert(await q('#perform').isDisabled());await hit('line0');await hit('cancel');await focus('pick-A');await read('#list','场次表·2');
  await hit('pick-B');await hit('line1');await hit('plain');await measure();await none('.takes,.person');await ordinary('.plain');
  await p.keyboard.press('Escape');await focus('pick-B');await read('#list','场次表·2');
  await hit('plain');await ordinary('.plain');await hit('perform');await checkRoom(null);await hit('home');
  await hit('pick-B');await hit('line1');await hit('perform');await checkRoom('B',1);await hit('list');
  await ordinary('#read-try1');await read('#read-try1','普通问话');await read('#read-try2','阿芜·南市渡工','拟用青屿站');await hit('read-try1');await checkRoom(null);
  await setRange(0,1,'forward');await p.keyboard.insertText('你');await hit('back');await focus('read-try1');await hit('resume');
  assert.equal((await draftNow())[0],draft);await hit('list');await hit('read-try1');assert.equal((await draftNow())[0],'你在渡口等灯亮。');
  extra.push(current);return;
 }
 const begin=taps,which=variant==='range'?1:0;
 await hit('pick-B');await noArt();await measure();await read('.person','南市渡工','另线');await read('.takes',...first);
 await hit('line1');await hit('cancel');await focus('pick-B');await read('#list','场次表·2');
 await hit('pick-A');await hit(mode);const g=await measure();assert.equal(g.font,size);assert.equal(g.at,0);assert.equal(g.art>0,mode==='wide');
 await read('.person','北渡旅客','主线');await read('.pair','远岸','灯下有人','近岸','红封未拆');await read('figcaption','未具名','不代表人物所见');
 await read('.takes',...first);await read('.effect','助手：掌灯','拟用青屿站','未交付','尚未选句');assert(await q('#perform').isDisabled());
 for(const id of ['far','near']){
  await hit(id);await measure();assert.equal(await q('#'+id).getAttribute('aria-pressed'),'true');
  if(mode==='wide')assert.equal(await q('.'+id).evaluate(e=>getComputedStyle(e).opacity),'1');else await none('#leaf svg');
 }
 await hit('line'+which);await read('.effect','阿芜·北渡旅客',first[which]);assert(await q('#perform').isEnabled());
 const selected=await measure();const other=skins[(skins.indexOf(skin)+1)%3];await set('look',other);
 // Range trial crosses the two treatments. Caret trial stays in its assigned one throughout.
 if(which)await hit(mode==='wide'?'type':'wide');await measure();await set('look',skin);
 if(which){await hit(mode);await focus(mode)}
 assert.equal(await q('#near').getAttribute('aria-pressed'),'true');await read('#line'+which,'已选',first[which]);
 await read('.effect','阿芜·北渡旅客',first[which]);assert.equal((await measure()).art,g.art);
 await hit('jump');await focus('openings');const target=await measure();
 await hit('stage');await focus('jump');await read('#line'+which,'已选',first[which]);await measure();
 await hit('perform');await checkRoom('A',which);await hit('verify');assert.equal(await q('.signed').count(),2);
 await setRange(which?2:3,which?4:3,which?'backward':'forward');const before=await draftNow();
 assert.deepEqual(before.slice(0,3),[draft,which?2:3,which?4:3]);if(which)assert.equal(before[3],'backward');
 await hit('list');await read('.catalog','1次本页试排');await measure();await hit('later');await measure();
 for(const [key,part,label] of [['try1','北渡旅客','拟用青屿站'],['oldA','北渡旅客','旧答：署名、执行与站未记'],['oldB','南市渡工','当次：白沙站']]){
  const t=await read('#read-'+key,part,label,'阿芜');assert.equal(t.includes('青禾·东港旅客'),key!=='oldB');
 }
 await hit('read-try1');await checkRoom('A',which);assert.deepEqual(await draftNow(),before);await hit('back');await focus('read-try1');
 await hit('read-oldB');await checkRoom('B',0,true);await none('.now');await hit('verify');assert.equal(await q('.signed').count(),2);
 await hit('back');await focus('read-oldB');await hit('read-oldA');await checkRoom('A',0,true);await read('.now','青禾·东港旅客');
 await hit('verify');await none('.signed');await read('#proof','不能据此判断');await hit('other');await checkRoom('B',0,true);
 await hit('other');await checkRoom('A',0,true);await none('.signed');await set('look',other);
 await p.setViewportSize({width:320,height:568});await set('size',24);await checkRoom('A',0,true);
 const cost=taps;await hit('resume');await focus('draft');assert.deepEqual(await draftNow(),before);await measure();
 await p.keyboard.insertText('岸');assert.equal((await draftNow())[0],which?'我在岸等灯亮。':'我在渡岸口等灯亮。');
 await read('.pen label','试排1','北渡');await read('#list','场次表·3');
 results.push({current,taps:taps-begin,back:taps-cost,...g,
   chosen:{effects:selected.topEffects,action:selected.topAction,past:selected.topPast,pick:target.pick,decision:target.decision}});
}
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME_BIN,args:['--disable-gpu','--disable-background-networking']});
 try{
  const p=await b.newPage({reducedMotion:'reduce',offline:true,serviceWorkers:'block'});p.setDefaultTimeout(3200);
  p.on('pageerror',e=>errors.push(String(e)));p.on('request',r=>r.url()===url?loaded++:errors.push('unexpected request'));
  await p.route('**/*',r=>r.request().url()===url?r.continue():r.abort());
  for(const win of windows)for(const skin of skins)for(const mode of ['wide','type'])for(const v of ['range','caret'])await suite(p,skin,win,mode,v);
  for(const skin of skins)for(const mode of ['wide','type'])await suite(p,skin,[320,568,24],mode,'cancel');
  assert.equal(loaded,54);assert.equal(results.length,48);assert.equal(extra.length,6);assert.deepEqual(errors,[]);
  for(let i=0;i<results.length;i+=2){
   const {current:_,chosen:x,taps:u,...a}=results[i],{current:__,chosen:y,taps:v,...c}=results[i+1];
   assert.deepEqual(a,c);assert.equal(u,v+2);assert.equal(u,results[i^2].taps);assert.equal(v,results[(i+1)^2].taps);
  }
  console.log(JSON.stringify({browser:b.version(),loaded,checks,taps,errors,extra,results}));
 }finally{await b.close()}
})().catch(e=>{console.error('FAIL',current,last,errors,e);process.exitCode=1});
