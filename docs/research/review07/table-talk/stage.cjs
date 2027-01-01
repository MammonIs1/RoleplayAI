'use strict';
// Offline comparison only. The five transcripts are from the observer. All disposition evidence,
// labels, authority and subsequent events below are additional, invented test inputs.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {chromium} = require('playwright-core');
const scenes = JSON.parse(fs.readFileSync(0, 'utf8'));
const reasons = {
  'named-NS': '只排一人，不缺答。',
  'no-model': '模型不可用，未递交。',
  blank: '收到空答，别再代问。',
  end: '未见正文，先核受理。',
  'old-missing': '关联助手不可用，未递交。'
};
assert.deepEqual(Object.keys(scenes), Object.keys(reasons));
const sizes = [[390,844,18],[320,568,24],[640,360,20]];

function cast({size, mode, lines, note, layout, proven}) {
  const html = document.documentElement;
  html.lang = 'zh-CN';
  html.dataset.mode = mode;
  html.style.setProperty('--size', size + 'px');
  function make(tag, cls, words) {
    const node = document.createElement(tag);
    node.className = cls;
    if (words) node.textContent = words;
    return node;
  }
  const main = make('main', 'scene');
  document.body.replaceChildren(main);
  const edition = {A:'分角本', B:'两岸灯', C:'渡口双刊'}[mode];
  function start(heading) {
    const mast = make('header', '');
    mast.append(make('span','','夜航　' + edition), make('span','','本机试排'));
    const title = make('h1','ask',heading);
    title.tabIndex = -1;
    main.replaceChildren(mast, title);
    main.scrollTop = 0;
    title.focus({preventScroll:true});
  }
  function button(label, fn, cls) {
    const n = make('button',cls,label);
    n.type = 'button';
    n.onclick = fn;
    return n;
  }
  function seat(id, part, tag) {
    const node = make('section',id === 'N' ? 'seat' : 'seat gap');
    const title = make('h2','');
    title.id = 'role-' + id;
    title.append(make('strong','',lines[1][0]), make('span','part',part));
    if (tag) title.append(make('span','tag',tag));
    node.setAttribute('aria-labelledby', title.id);
    node.append(title);
    return node;
  }
  // These references are deliberately independent of both the displayed names and the current order.
  const grant = Object.freeze({assignment:'scene.1:S', credit:'S:1', agent:'S:base', site:'s:1',
    question:'q.1', previous:'n.1', use:'接前句', receipt:proven ? '未受理已核' : '无凭', read:true});
  let live = {...grant};
  const ledger = [];
  window.result = () => ledger;
  window.change = delta => { live = {...live, ...delta}; };
  const allowed = () => grant.receipt === '未受理已核' && !ledger.length &&
    Object.keys(grant).every(k => grant[k] === live[k]);
  function read(back) {
    start(lines[0][2]);
    const company = make('div', 'company');
    const north = seat('N','北渡旅客','已答');
    north.append(make('blockquote','say',lines[1][2]));
    const south = seat('S','南市渡工','');
    const cue = make('p','cue',note);
    company.append(north, south);
    main.append(company);
    const holder = layout === 'gap' ? south : main;
    if (layout === 'tail') cue.classList.add('tail');
    holder.append(cue);
    if (!allowed()) return;
    const action = button('看南市渡工将听到什么', preview, 'check');
    holder.append(action);
    if (back) action.focus();
  }
  function preview() {
    start('只补南市渡工这一句');
    const copy = make('section','contract');
    copy.append(make('p','aux','南市渡工 · 南站　不重问旅客'),
      make('p','', '我问：' + lines[0][2]), make('p','', '旅客说：' + lines[1][2]));
    main.append(copy);
    const status = make('p','alert');
    status.setAttribute('role','status');
    const confirm = button('模拟只交南站一次', () => {
      if (!allowed()) {
        status.textContent = '场次有变，未补。';
      } else {
        ledger.push({...grant});
        status.textContent = '模拟已交南站，未有回信。';
      }
      main.replaceChildren(status);
      status.tabIndex = -1;
      status.focus();
    },'confirm');
    main.append(confirm,button('返回，不补',() => read(true),'back'),status);
  }
  read(false);
}

async function run() {
  const browser = await chromium.launch({executablePath:process.env.CHROME_BIN,
    args:['--disable-background-networking','--disable-gpu']});
  const errors = [], metrics = [], long = [];
  const count = {withheld:0, back:0, stale:0, once:0};
  try {
    for (const [width,height,size] of sizes) for (const mode of 'ABC') {
      const context = await browser.newContext({viewport:{width,height}, offline:true, hasTouch:true,
        reducedMotion:'reduce',serviceWorkers:'block',acceptDownloads:false});
      await context.route('**/*', r => { errors.push('network'); return r.abort(); });
      const page = await context.newPage();
      page.setDefaultTimeout(3500);
      page.on('pageerror', e => errors.push(e.message));
      await page.addStyleTag({path:path.join(__dirname,'stage.css')});
      async function geometry() {
        const box = await page.evaluate(() => {
          const nodes = [...document.querySelectorAll('button')];
          const all = [document.documentElement,document.querySelector('main'), ...nodes];
          const last = nodes.at(-1) || document.querySelector('.cue');
          return {bottom:Math.ceil(last.getBoundingClientRect().bottom),
            fits:all.every(n => n.scrollWidth <= n.clientWidth+1),
            touch:nodes.every(n => n.offsetHeight>=48 && n.offsetWidth>=48)};
        });
        assert(box.fits && box.touch, JSON.stringify({mode,width,box}));
        return box.bottom;
      }
      const byName = name => page.getByRole('button',{name,exact:true});
      const check = byName('看南市渡工将听到什么');
      const send = byName('模拟只交南站一次');
      const retry = '已核未受理，可只补这一句。';
      for (const [key,note] of Object.entries(reasons)) {
        await page.evaluate(cast, {size,mode,lines:scenes[key],note,layout:'gap',proven:false});
        await geometry();
        assert.equal(await page.locator('.gap .cue').innerText(),note);
        assert.equal(await page.getByRole('button').count(),0);
        assert.deepEqual(await page.evaluate(() => window.result()),[]);
        count.withheld++;
      }
      const open = layout => page.evaluate(cast,{size,mode,lines:scenes.end,note:retry,layout,proven:true});
      // Compare identical words placed at the end of the transcript vs. attached to the role.
      for (const layout of ['tail','gap']) {
        await open(layout);
        const bottom = await geometry();
        assert.equal(await page.locator('.gap button').count(), Number(layout === 'gap'));
        await check.tap();
        assert.match(await page.locator('.contract').innerText(), /南站.*不重问旅客[\s\S]*下一班船呢？[\s\S]*我在北渡等。/);
        const preview = await geometry();
        await byName('返回，不补').tap();
        assert(await check.evaluate(n => n === document.activeElement));
        assert.deepEqual(await page.evaluate(() => window.result()),[]);
        metrics.push([mode,width,layout,bottom,bottom<=height,preview,preview<=height]);
        count.back++;
      }
      // Stress test only: extend the traveller's preceding line, not the disposition or the action.
      // Compare the first view with the same view after explicitly returning to the gap.
      const extended = structuredClone(scenes.end);
      extended[1][2] += '岸上的灯挨个熄了。隔着雾，连那边的钟都听不清。码头挂着一面木牌，写着要等水涨。' +
        '守夜人来换了两回灯油，也没带船期来。我想再等一会儿，免得错过末班。';
      for (const layout of ['tail','gap']) {
        await page.evaluate(cast,{size,mode,lines:extended,note:retry,layout,proven:true});
        const before = await geometry();
        await check.tap();
        await geometry();
        assert((await page.locator('.contract').innerText()).includes(extended[1][2]));
        await byName('返回，不补').tap();
        const after = await geometry();
        const top = await page.locator('.gap h2').evaluate(n => Math.floor(n.getBoundingClientRect().top));
        assert(await check.evaluate(n => n === document.activeElement));
        assert.deepEqual(await page.evaluate(() => window.result()),[]);
        long.push([mode,width,layout,before,before<=height,top,after,top>=0 && after<=height]);
      }
      // No automatic re-assignment even if the actor's printed name and all words are unchanged.
      for (const change of [{site:'s:2'}, {agent:'S:helper'}, {credit:'N:1'}, {receipt:'已有答'},
                             {previous:'n.2'}, {question:'q.2'}, {use:'独立核'}, {read:false}, {}]) {
        await open('gap');
        await check.tap();
        await page.evaluate(d => window.change(d), change);
        await send.tap();
        const ledger = await page.evaluate(() => window.result());
        assert.equal(await page.getByRole('button').count(),0);
        if (Object.keys(change).length) {
          assert.deepEqual(ledger, []);
          assert.equal(await page.getByRole('status').innerText(), '场次有变，未补。');
          count.stale++;
        } else {
          assert.equal(ledger.length,1);
          assert.deepEqual([ledger[0].assignment,ledger[0].site,ledger[0].previous],['scene.1:S','s:1','n.1']);
          assert.match(await page.getByRole('status').innerText(), /未有回信/);
          count.once++;
        }
      }
      await context.close();
    }
    assert.deepEqual(errors, []);
    console.log('offline rehearsal',JSON.stringify(count),JSON.stringify(metrics));
    console.log('long preceding speech', JSON.stringify(long));
  } finally { await browser.close(); }
}
run().catch(e => { console.error(e); process.exitCode = 1; });
