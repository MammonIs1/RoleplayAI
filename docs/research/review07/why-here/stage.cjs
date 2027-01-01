'use strict';
// A closed reading experiment. The synthetic caller explicitly grants inspection, not transmission.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const {chromium} = require('playwright-core');
const cases = JSON.parse(fs.readFileSync(0, 'utf8'));
const sizes = [[390,844,18], [320,568,24], [640,360,20]];

function render({edition, font, order, headline, proof}) {
  const root = document.documentElement;
  root.lang = 'zh-CN';
  root.dataset.edition = edition;
  root.style.fontSize = font + 'px';
  const main = document.createElement('main');
  document.body.replaceChildren(main);
  function el(tag, cls, text) {
    const node = document.createElement(tag);
    node.className = cls;
    if (text) node.textContent = text;
    return node;
  }
  const stamp = {A:'晴昼　校时笺', B:'蓝夜　回航灯', C:'画报　勘误栏'}[edition];
  function focus(node) {
    node.tabIndex = -1;
    node.focus({preventScroll:true});
  }
  function page(title) {
    const head = el('header','');
    head.append(el('b','',stamp),el('span','','离线'));
    const h = el('h1','actor',title);
    main.replaceChildren(head,h);
    main.scrollTop = 0;
    focus(h);
  }
  let live = {line:1, choice:1, revision:1, destination:'X', purpose:'发言', read:true};
  const granted = {...live};
  const current = () => Object.keys(granted).every(k => live[k] === granted[k]);
  window.change = field => {
    live[field] = null;
    if (!current()) { proof = null; page('条件已变，请重新核对。'); }
  };
  function action(text, exec) {
    const button = el('button','',text);
    button.onclick = () => { if (current()) exec(); };
    return button;
  }
  function returnTo(button) {
    button.focus({preventScroll:true});
    button.scrollIntoView({block:'nearest'});
  }
  function home(back=false) {
    page('下一班船呢？');
    const review = action('查这次的改时', () => read());
    main.append(el('h2','',headline.who),el('blockquote','',headline.text),review);
    if (back) returnTo(review);
  }
  function describe() {
    if (!proof.cause) return [proof.excerpt === '撤回八点。改九点。' ? '带了改九点' :
      proof.excerpt ? '改时只带了开头' : '没带改时','为什么，查不到。'];
    if (!proof.excerpt && proof.listed) return ['没带改时','明细列了两条，只留下旧表。'];
    if (proof.excerpt.endsWith('…')) return ['改时只带了开头','限额截在新时间之前。'];
    if (proof.excerpt === '撤回八点。改九点。') return ['带了改九点',`前话倒数第${proof.rank}，在末八条内。`];
    if (proof.cause === 'quota') return ['只带了旧表','改时没进世界书额度。'];
    if (proof.cuts.length) return ['两条都没带','整段世界书被裁掉。'];
    if (proof.cause === 'scope') return ['没带改时','这席没读到那句前话。'];
    if (proof.cause === 'version') return ['没带改时','当时读第二稿，不是现在这稿。'];
    if (proof.cause === 'range') return ['没带改时',`前话倒数第${proof.rank}，查词只看末八条。`];
    throw Error('unclassified witness');
  }
  function origin() {
    const section = el('section','trail');
    const input = proof.origin ? `北渡说「${proof.origin}」` : '未带北渡前话';
    section.append(el('h2','','先看前话'),el('blockquote','source',input));
    const window = el('div','window');
    window.append(el('span','',`这席读到 ${proof.size} 条`));
    if (proof.rank) {
      const steps = el('div','steps');
      steps.setAttribute('aria-hidden','true');
      // Newest at the reading edge; one extra position outside the eight-line activation window.
      for (let i = Math.min(9,proof.size); i > 0; --i) {
        steps.append(el('i', (i > 8 ? 'outside ' : '') + (proof.rank === i ? 'lit' : ''), String(i)));
      }
      window.append(steps, el('span','',`紫帆 · 倒数第${proof.rank}条`));
    }
    section.append(window,el('h2','','再对收体'));
    if (proof.old) section.append(el('p','old','旧表　八点开船。'));
    section.append(el('p','change','改时　' + (proof.excerpt || '无此句')),
      el('p','note',`本机估算 ${proof.tokens} / ${proof.budget}。没有核对服务用量。`));
    return section;
  }
  function read(back=false) {
    page(headline.who);
    const exit = action('回原处', () => home(true));
    if (!proof) {
      main.append(el('h2','','查不到这一次。'),el('p','','上次构建不能替它作证。'),exit);
      return;
    }
    const [result, why] = describe();
    const verdict = el('section','verdict');
    verdict.append(el('h2','result',result), el('p','why',why),
      el('p','outcome',proof.status === 400 ? '本机拒绝，没留下答话。' : '本机应答，已留一句。'));
    const more = action('查前话去向', () => {
      page(headline.who);
      main.append(el('h2','reverse',proof.origin ? '前话进了请求' : '前话没进请求'),
        el('p','tie',result+'。'+why),origin(),action('回到改时', () => read(true)));
    });
    const detail = origin();
    main.append(...(order === 'trail' ? [detail,verdict] : [verdict,detail]),more,exit);
    if (back) returnTo(more);
  }
  home();
}

async function test() {
  const browser = await chromium.launch({executablePath:process.env.CHROME_BIN,
      args:['--disable-gpu','--disable-background-networking']});
  const errors = [], measures = [];
  const expected = {
    both:'带了改九点', scope:'没带改时', eighth:'带了改九点', ninth:'没带改时',
    'ninth-no-user':'带了改九点', 'ninth-no-peer':'没带改时', 'back-last':'没带改时',
    'pad-2311':'改时只带了开头', 'pad-2323':'没带改时', 'pad-2333':'两条都没带',
    heavy:'只带了旧表', denied:'带了改九点'
  };
  assert.deepEqual(Object.keys(cases).sort(),Object.keys(expected).sort());
  let unknown=0, revoked=0, returned=0, incomplete=0;
  try {
    for (const [width,height,font] of sizes) for (const edition of 'ABC') {
      const context = await browser.newContext({viewport:{width,height},offline:true,hasTouch:true,
        reducedMotion:'reduce', serviceWorkers:'block',acceptDownloads:false});
      await context.route('**/*',r => {errors.push('network'); return r.abort();});
      const p = await context.newPage();
      p.setDefaultTimeout(3000);
      p.on('pageerror',e => errors.push(e.message));
      await p.addStyleTag({path:path.join(__dirname,'stage.css')});
      const setup = (s,order,grant=true) => p.evaluate(render,{edition,font,order,
        headline:{who:`${s.name} · 南市 X　第${s.round}轮`, text:s.reply || '未留下答话'},proof:grant?s:null});
      const by = name => p.getByRole('button',{name,exact:true});
      const enter = by('查这次的改时'), more = by('查前话去向');
      const check = async () => assert(await p.evaluate(() => {
        const buttons = [...document.querySelectorAll('button')];
        return buttons.every(b => b.offsetHeight >= 48 && b.offsetWidth >= 48) &&
          [document.documentElement,document.querySelector('main'),...buttons].every(b => b.scrollWidth <= b.clientWidth+1);
      }),edition+':'+width);
      for (const [id,s] of Object.entries(cases)) {
        await setup(s,'answer',false);
        await enter.tap();
        assert.equal(await more.count(),0);
        assert.match(await p.locator('main').innerText(),/查不到这一次/);
        assert.doesNotMatch(await p.locator('main').innerText(),/八点|九点|紫帆|东岸/);
        unknown++;
        await setup({...s,cause:null},'answer'); await enter.tap();
        assert.equal(await p.locator('.result').innerText(),['both','eighth','ninth-no-user','denied'].includes(id)?
          '带了改九点':id==='pad-2311'?'改时只带了开头':'没带改时');
        assert.equal(await p.locator('.why').innerText(),'为什么，查不到。');
        incomplete++;
        for (const order of ['trail','answer']) {
          await setup(s,order); await check();
          const original = await p.locator('main').innerText();
          await enter.tap(); await check();
          const m = await p.evaluate(() => {
            const get = cls => document.querySelector('.'+cls);
            const seen = cls => {
              const r = document.createRange(); r.selectNodeContents(get(cls));
              const boxes = [...r.getClientRects()];
              return boxes.length && boxes.every(b => b.top>=-1 && b.bottom<=innerHeight+1);
            };
            const core = ['actor','result','why','outcome'].every(seen);
            return {core,withSource:core && Boolean(seen('source')),result:get('result').innerText,
              outcome:get('outcome').innerText,excerpt:get('change').textContent,who:get('actor').textContent};
          });
          assert.equal(m.result,expected[id]);
          assert.equal(m.outcome,id==='denied'?'本机拒绝，没留下答话。':'本机应答，已留一句。');
          assert.equal(m.excerpt,'改时　'+(s.excerpt||'无此句'));
          assert.equal(m.who,`${s.name} · 南市 X　第${s.round}轮`);
          if (!s.rank) assert.doesNotMatch(await p.locator('main').innerText(), /紫帆/);
          measures.push({width,edition,id,order,...m});
          await more.tap(); await check();
          assert.equal(await p.locator('.actor').innerText(),m.who);
          assert.equal(await p.locator('.reverse').innerText(),s.origin?'前话进了请求':'前话没进请求');
          assert((await p.locator('.tie').innerText()).startsWith(expected[id]));
          await by('回到改时').tap();
          assert(await more.evaluate(b=>b===document.activeElement));
          await by('回原处').tap();
          assert(await enter.evaluate(b=>b===document.activeElement));
          assert.equal(await p.locator('main').innerText(),original);
          returned++;
        }
      }
      for (const key of ['line','choice','revision','destination','purpose','read']) {
        await setup(cases.both,'answer'); await enter.tap();
        await more.scrollIntoViewIfNeeded();
        const box = await more.boundingBox();
        await p.mouse.move(box.x+box.width/2,box.y+box.height/2); await p.mouse.down();
        await p.evaluate(k=>window.change(k),key); await p.mouse.up();
        assert.equal(await p.locator('button').count(),0);
        assert.doesNotMatch(await p.locator('main').textContent(), /阿芜|紫帆|八点|九点/);
        revoked++;
      }
      await context.close();
    }
    assert.deepEqual(errors,[]);
    console.log('reading', {returned,unknown,incomplete,revoked});
    for (const order of ['trail','answer']) for (const [width] of sizes) {
      const part = measures.filter(m => m.order===order && m.width===width);
      const counts = key => [...'ABC'].map(e=>part.filter(m=>m.edition===e && m[key]).length);
      console.log(order,width,part.length,'core',counts('core'),'withSource',counts('withSource'));
    }
  } finally {await browser.close();}
}
test().catch(error=>{console.error(error);process.exitCode=1;});
