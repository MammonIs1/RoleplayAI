'use strict';
const assert = require('node:assert/strict');
const path = require('node:path');
const {chromium} = require('playwright-core');
const scenes = JSON.parse(require('node:fs').readFileSync(0, 'utf8'));
const sizes = [[390,844,18],[320,568,24],[640,360,20]];
const stable = ['角色后','角色后','角色后'];
const gain = ['无','角色后','无'];
const moved = ['问后','角色后','角色后'];
const born = ['无','角色后','角色后'];
const lost = ['角色后','无','无'];
const order = ['最前','角色后','角色后'];
const expected = {grow:[stable,gain], shrink:[stable,['角色后','角色后·09:3…','角色后']],
  move:[stable,['无','角色后·09:3…','无']],stable:[stable,stable],suffix:[moved,born],filtered:[moved,moved],
  parent:[lost,lost],other:[born,born],self:[born,born],priority:[order,order]};

// Only place one permitted sample in the document. There is no apply, share or network path.
function draw({skin, font, mode, sample}) {
  const root=document.documentElement;
  root.lang='zh-CN';root.dataset.skin=skin;root.style.fontSize=font+'px';
  const node=(tag,cls='',text='')=>{
    const x=document.createElement(tag);x.className=cls;x.textContent=text;return x;
  };
  const main=node('main');document.body.replaceChildren(main);
  const title={A:'晴昼　行校', B:'蓝夜　分轨', C:'画报　套印'}[skin];
  let stamp=0, allowed=true;
  const heads=['原来','关后','再开'], names=['北渡 N','南市 X'];
  function key(text,fn) {
    const button=node('button','',text),at=stamp;
    button.onclick=()=>{if(allowed && at===stamp) fn();};return button;
  }
  function pane(phase,text) {
    stamp++; main.dataset.phase=phase;
    const cap=node('header');cap.append(node('span','',title),node('span','','离线 · 不写入'));
    const h=node('h1','',text);h.tabIndex=-1;main.replaceChildren(cap,h);main.scrollTop=0;h.focus({preventScroll:true});
  }
  window.invalidate=()=>{allowed=false;sample=null;pane('expired','依据已变，请重新核对');};
  function source(back=false) {
    if(!sample){pane('unknown','未获准查看');return;}
    pane('source','One line only.');
    main.append(node('p','','全局提示 · 开着'),node('p','','只试关这一句，查旁句有没有变。'));
    const b=key('试关',()=>review(mode));main.append(b);if(back)b.focus();
  }
  function review(which) {
    root.dataset.order=which;
    pane('review','试关 One line only.');
    const cue=node('p','cue');cue.append(node('span','','旁句：'),node('strong','',sample.label));main.append(cue);
    const score=node('div','score');
    function group(who,coords) {
      const sec=node('section'), lane=node('div','lane');sec.append(node('h2','',who),lane);
      for(const [i,j] of coords) {
        const value=sample.seats[i][j];
        const row=node('div','row');
        row.append(node('span','',which==='seat'?heads[j]:names[i]),node('b',value===sample.seats[i][0]?'':'changed',value));
        lane.append(row);
      }
      score.append(sec);
    }
    if(which==='seat') names.forEach((who,i)=>group(who,heads.map((_,j)=>[i,j])));
    else heads.forEach((when,j)=>group(when,names.map((_,i)=>[i,j])));
    const irreversible=sample.seats.some(row=>row[0]!==row[2]);
    const foot=node('footer');
    foot.append(key('回原句',()=>source(true)),key(which==='seat'?'按步骤':'按人看',()=>review(which==='seat'?'step':'seat')));
    const proof=node('div','proof'),aside=node('aside');
    aside.append(node('strong','result',irreversible?'再开旁句也不同':'本例再开旁句如初'),
      node('p','why',sample.why),node('p','line source',sample.legacy?'合成旧行 · 指定引用':'设置可建 · 默认全局'),foot);
    proof.append(score,aside);main.append(proof);
    main.append(node('p','line','最前、角色后指系统段；问后指用户问题末尾。无指没有这句。省略号为本例实际截口，不是界面省略。'));
  }
  source();
}

function measure() {
  const all=sel=>[...document.querySelectorAll(sel)];
  function fits(r) {return r.left>=-1 && r.top>=-1 && r.right<=innerWidth+1 && r.bottom<=innerHeight+1;}
  function textVisible(e) {
    const r=document.createRange();r.selectNodeContents(e);
    const rects=[...r.getClientRects()];return rects.length>0 && rects.every(fits);
  }
  const core=all('h1,.cue,h2,.row,.result').every(textVisible);
  const whole=core&&all('.why,.source,footer').every(textVisible)&&all('button').every(e=>fits(e.getBoundingClientRect()));
  return {core,whole,legend:whole&&all('.line').every(textVisible),
    safe:all('html,main,section,.score,.lane,.row,button').every(e=>e.scrollWidth<=e.clientWidth+1)&&
      all('button').every(e=>e.offsetHeight>=48 && e.offsetWidth>=48),
    table:all('section').map(s=>[s.querySelector('h2').textContent,...[...s.querySelectorAll('.row')].map(
      e=>[...e.children].map(x=>x.textContent))]),result:all('.result')[0].textContent};
}

async function test() {
  assert.deepEqual(Object.keys(scenes).sort(),Object.keys(expected).sort());
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN,args:['--disable-gpu','--disable-background-networking']});
  const errors=[],marks=[];let back=0,denied=0,stale=0,rotated=0;
  try {
    for(const [width,height,font] of sizes) for(const skin of 'ABC') {
      const ctx=await browser.newContext({viewport:{width,height},offline:true,hasTouch:true,
        serviceWorkers:'block',acceptDownloads:false,reducedMotion:'reduce'});
      await ctx.route('**/*',r=>{errors.push('network');return r.abort();});
      const p=await ctx.newPage();p.setDefaultTimeout(4000);p.on('pageerror',e=>errors.push(e.message));
      await p.addStyleTag({path:path.join(__dirname,'stage.css')});
      const setup=(sample,mode='seat')=>p.evaluate(draw,{sample,skin,font,mode});
      const btn=name=>p.getByRole('button',{name,exact:true});
      const tap=name=>btn(name).tap();
      async function verify(key,mode) {
        const mark=await p.evaluate(measure);assert(mark.safe,[width,skin,key,mode].join(':'));
        const [n,x]=expected[key],heads=['原来','关后','再开'];
        assert.deepEqual(mark.table,mode==='seat'?[[ '北渡 N',...n.map((v,i)=>[heads[i],v]) ],
          [ '南市 X',...x.map((v,i)=>[heads[i],v]) ]]:heads.map((h,j)=>[h,['北渡 N',n[j]],['南市 X',x[j]]]));
        assert.equal(mark.result,(n[0]===n[2]&&x[0]===x[2])?'本例再开旁句如初':'再开旁句也不同');
        return mark;
      }
      for(const mode of ['seat','step']) for(const [key,s] of Object.entries(scenes)) {
        assert.deepEqual(s.seats,expected[key]);await setup(s,mode);await tap('试关');
        marks.push({width,skin,mode,key,...await verify(key,mode)});
        await tap(mode==='seat'?'按步骤':'按人看');await verify(key,mode==='seat'?'step':'seat');rotated++;
        await tap('回原句');assert(await btn('试关').evaluate(b=>b===document.activeElement));back++;
      }
      await setup(null);assert.equal(await p.locator('button').count(),0);denied++;
      for(const mode of ['seat','step']) {
        await setup(scenes.suffix,mode);await tap('试关');const b=btn('回原句');await b.scrollIntoViewIfNeeded();
        const r=await b.boundingBox();await p.mouse.move(r.x+r.width/2,r.y+r.height/2);await p.mouse.down();
        await b.evaluate(x=>{window.invalidate(); x.click();});await p.mouse.up();
        assert.equal(await p.locator('main').getAttribute('data-phase'),'expired');
        assert.doesNotMatch(await p.locator('main').textContent(),/潮时|One line|北渡|南市/);
        assert.equal(await p.locator('button').count(),0);stale++;
      }
      await ctx.close();
    }
    assert.deepEqual(errors,[]);console.log('checks',{back,rotated,denied,stale});
    for(const mode of ['step','seat']) for(const [width] of sizes) {
      const samples=marks.filter(v=>v.mode===mode && v.width===width);
      const count=k=>[...'ABC'].map(s=>samples.filter(v=>v.skin===s && v[k]).length);
      console.log(mode,width,'core',count('core'),'whole',count('whole'),'legend',count('legend'),
        [...new Set(samples.filter(v=>!v.whole).map(v=>v.key))].join('/'));
    }
  } finally {await browser.close();}
}
test().catch(e=>{console.error(e);process.exitCode=1;});
