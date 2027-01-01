'use strict';
const assert = require('node:assert/strict');
const path = require('node:path');
const {chromium} = require('playwright-core');
const scenes = JSON.parse(require('node:fs').readFileSync(0, 'utf8'));
const sizes = [[390,844,18],[320,568,24],[640,360,20]];
const expect = {
  mixed:['无','八点','更正、八点','八点'], gate:['更正','更正','无','更正'],
  ref:['更正、八点','更正、八点','更正、八点','八点'],
  cn:['更正','更正','无','更正'], en:['更正','更正','无','更正'],
  tie:['更正、八点','八点、更正','更正','八点'], length:['八点、更正','八点、更正','八点、更正','八点·截断'],
  split:['更正','更正','无','无']
};

// Simulated review and commit affect this one in-memory example only. No server, storage or timers.
function draw({skin, font, mode, sample}) {
  const root = document.documentElement;
  root.dataset.skin = skin;
  root.lang = 'zh-CN';
  root.style.fontSize = font + 'px';
  const el = (tag, cls='', text='') => {
    const x = document.createElement(tag); x.className = cls; x.textContent = text; return x;
  };
  const main = el('main'); document.body.replaceChildren(main);
  const label = {A:'晴昼　校题纸', B:'蓝夜　双闸', C:'画报　对版'}[skin];
  let phase='start', authorized=false, ticket=0;
  const now = {book:7,row:2,sibling:3,draft:4,scope:1,destination:'X',read:true,edit:true};
  const then = {...now};
  const fresh = () => Object.keys(then).every(k=>then[k]===now[k]);
  const record = {title:sample?.old, writes:0};
  window.record = () => ({phase,writes:record.writes,authorized});
  function pane(state, title) {
    phase=state; ticket++;
    const head=el('header'); head.append(el('b','',label),el('span','','离线试排'));
    const h=el('h1','title',title); main.replaceChildren(head,h);
    h.tabIndex=-1; h.focus({preventScroll:true}); main.scrollTop=0;
  }
  function stop() { authorized=false; pane('invalid','条件变化，已撤下试样'); }
  window.invalidate = key=>{now[key]=null; stop();};
  function key(caption, action) {
    const b=el('button','',caption), id=ticket;
    b.onclick=()=>{ if (!fresh()) return stop(); if (ticket===id) action(); };
    return b;
  }
  function editorial(back=false) {
    authorized=false;
    if (!sample) {pane('unknown','无法核对，不改动'); return;}
    pane('edit',`${record.title} → ${sample.new}`);
    main.append(el('p','','改的是随条目带入请求的题名。'));
    const review=key('试读改动',preview); main.append(review);
    if (back) review.focus();
  }
  function preview() {
    pane('trial',`${sample.old} → ${sample.new}`);
    const result=el('p','verdict');
    result.append(el('strong','',sample.permit?'未写入':'暂停改名'),el('span','',sample.cause));
    const pairs=el('div','pairs');
    function group(cue, lines) {
      const section=el('section'); section.append(el('h2','',cue));
      for (const [l,r] of lines) {
        const line=el('p','fact'); line.append(el('b','',l),el('i','',r)); section.append(line);
      }
      pairs.append(section);
    }
    if (mode==='edition') {
      group('原题',sample.cases.map(x=>[x.cue,x.before]));
      group('改题',sample.cases.map(x=>[x.cue,x.after]));
    } else {
      for (const x of sample.cases) group(x.cue, [['原 '+x.before,'改 '+x.after]]);
    }
    main.append(result,pairs,el('small','','南市 X · 八点＝八点开船。更正＝撤回八点，改九点。无＝两句都没带。'));
    const foot=el('footer'); foot.append(key('回编辑',()=>editorial(true)));
    if (sample.permit) foot.append(key('批准改题',approve));
    main.append(foot);
  }
  function approve() {
    if (!sample.permit || !fresh()) return stop();
    authorized=true; pane('review','已批准，未写入');
    main.append(el('p','',`只改题名：${sample.old} → ${sample.new}`));
    const footer=el('footer');
    footer.append(key('撤回批准',()=>editorial(true)),key('写入试样',()=>{
      if (!authorized || !fresh() || record.title!==sample.old || record.writes) return stop();
      record.title=sample.new; record.writes++; authorized=false; pane('done','试样题名：'+record.title);
    }));
    main.append(footer);
  }
  editorial();
}

function measure() {
  const all = sel=>[...document.querySelectorAll(sel)];
  const visible = x=>{
    const r=document.createRange(); r.selectNodeContents(x);
    const boxes=[...r.getClientRects()];
    return boxes.length>0 && boxes.every(b=>b.top>=-1 && b.bottom<=innerHeight+1 && b.left>=-1 && b.right<=innerWidth+1);
  };
  const core=all('h1,.verdict,h2,.fact').every(visible);
  const plus=core&&all('small,button').every(visible);
  const whole=plus&&all('button').every(b=>{
    const box=b.getBoundingClientRect();
    return box.top>=-1 && box.bottom<=innerHeight+1 && box.left>=-1 && box.right<=innerWidth+1;
  });
  return {core,plus,whole,
    fit:all('html,main,section,p,button').every(e=>e.scrollWidth<=e.clientWidth+1)
      &&all('button').every(b=>b.offsetWidth>=48 && b.offsetHeight>=48),
    items:all('section').map(s=>[s.querySelector('h2').textContent,...[...s.querySelectorAll('p')].map(l=>[...l.children].map(x=>x.textContent))])};
}

async function test() {
  assert.deepEqual(Object.keys(scenes).sort(),Object.keys(expect).sort());
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN,args:['--disable-gpu','--disable-background-networking']});
  const errors=[], marks=[];
  let back=0, denied=0, stale=0, written=0;
  try {
    for (const [width,height,font] of sizes) for (const skin of 'ABC') {
      const ctx=await browser.newContext({viewport:{width,height},offline:true,hasTouch:true,
        serviceWorkers:'block',acceptDownloads:false,reducedMotion:'reduce'});
      await ctx.route('**/*',r=>{errors.push('network');return r.abort();});
      const p=await ctx.newPage();p.setDefaultTimeout(3500);
      p.on('pageerror',e=>errors.push(e.message));
      await p.addStyleTag({path:path.join(__dirname,'stage.css')});
      const setup=(sample,mode='cue')=>p.evaluate(draw,{sample,skin,font,mode});
      const btn=name=>p.getByRole('button',{name,exact:true});
      const tap=name=>btn(name).tap();
      const state=async(phase,writes=0,authorized=false)=>assert.deepEqual(await p.evaluate(()=>window.record()),{phase,writes,authorized});
      for (const mode of ['edition','cue']) for (const [k,s] of Object.entries(scenes)) {
        const [a,b]=s.cases;
        assert.deepEqual([a.before,a.after,b.before,b.after],expect[k]);
        await setup(s,mode);await tap('试读改动');await state('trial');
        const m=await p.evaluate(measure);assert(m.fit, [width,skin,k,mode].join(':'));
        assert.deepEqual(m.items, mode==='edition' ? [['原题',[a.cue,a.before],[b.cue,b.before]],['改题',[a.cue,a.after],[b.cue,b.after]]]
          :s.cases.map(x=>[x.cue,['原 '+x.before,'改 '+x.after]]));
        assert.equal(await btn('批准改题').count(),Number(k==='split'));
        assert.equal(await btn('写入试样').count(),0);
        marks.push({width,skin,mode,k,...m});
        await tap('回编辑');await state('edit');
        assert(await btn('试读改动').evaluate(b=>b===document.activeElement));back++;
      }
      await setup(null);await state('unknown');
      assert.equal(await p.locator('button').count(),0);
      assert.doesNotMatch(await p.locator('main').textContent(),/紫帆|八点|勘误|旧表/);denied++;
      async function ready() {
        await setup(scenes.split);await tap('试读改动');await tap('批准改题');await state('review',0,true);
        assert((await p.evaluate(measure)).fit);
      }
      await ready();await tap('撤回批准');await state('edit');
      await ready();await btn('写入试样').evaluate(b=>{b.click(); b.click();});await state('done',1);
      assert.equal(await p.locator('h1').innerText(),'试样题名：勘误');written++;
      for (const field of ['book','row','sibling','draft','scope','destination','read','edit']) {
        await ready();const button=btn('写入试样');await button.scrollIntoViewIfNeeded();
        const rect=await button.boundingBox();
        await p.mouse.move(rect.x+rect.width/2,rect.y+rect.height/2);await p.mouse.down();
        await button.evaluate((b,key)=>{window.invalidate(key); b.click();},field);await p.mouse.up();
        await state('invalid');assert.equal(await p.locator('button').count(),0);
        assert.doesNotMatch(await p.locator('main').textContent(),/紫帆|八点|改时|勘误/);stale++;
      }
      await ctx.close();
    }
    assert.deepEqual(errors,[]);console.log('checks',{back,denied,stale,written});
    for (const mode of ['edition','cue']) for (const [w] of sizes) {
      const rows=marks.filter(m=>m.width===w && m.mode===mode);
      const score=x=>[...'ABC'].map(s=>rows.filter(m=>m.skin===s && m[x]).length);
      console.log(mode,w,'both',score('core'),'with key & labels',score('plus'),'whole',score('whole'),
        [...new Set(rows.filter(m=>!m.whole).map(m=>m.k))].join('/'));
    }
  } finally {await browser.close();}
}
test().catch(e=>{console.error(e);process.exitCode=1;});
