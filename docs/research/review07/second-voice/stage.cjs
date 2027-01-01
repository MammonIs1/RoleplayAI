'use strict';
// A private rehearsal: three projections from the observer plus explicit test-only rights and provenance.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const {chromium} = require('playwright-core');
const trials = JSON.parse(fs.readFileSync(0, 'utf8'));
const sizes = [[390,844,18], [320,568,24], [640,360,20]];

function render({mode, size, sample, kind, known, from, start, extra, pair}) {
  const root = document.documentElement;
  root.dataset.mode = mode;
  root.lang = 'zh-CN';
  root.style.setProperty('--size', size + 'px');
  function make(tag, cls, text) {
    const el = document.createElement(tag);
    el.className = cls;
    if (text) el.textContent = text;
    return el;
  }
  function focus(el) {
    el.tabIndex = -1;
    el.focus({preventScroll:true});
  }
  function button(text, action, cls='') {
    const el = make('button',cls,text);
    el.type = 'button';
    el.onclick = action;
    return el;
  }
  const main = make('main','');
  document.body.replaceChildren(main);
  const editions = {A:'台词校样', B:'夜航岔道', C:'渡口副刊'};
  function page(text) {
    const head = make('header','');
    head.append(make('span','',editions[mode]),make('span','','离线试读'));
    const h = make('h1','',text);
    main.replaceChildren(head,h);
    main.scrollTop = 0;
    focus(h);
  }
  const label = ([name,id]) => name + ' · ' + {S:'南市渡工', L:'守灯人', N:'北渡旅客'}[id];
  const [q,first,last] = sample.before;
  const person = label(last);
  const record = [];
  // Artificial, not inferred from the transcript. The D action asks for a separate suggestion,
  // not adoption of the observed application reply, and cannot retry or call the group.
  let expected = Object.freeze({branch:1, version:1, preceding:1, actor:last[1], purpose:kind,
    dest:sample.site, settings:1, read:true, disclose:true, request:1});
  let live = {...expected};
  const same = () => Object.keys(expected).every(k => live[k] === expected[k]);
  window.receipts = () => record;
  window.advance = change => {
    live = {...live,...change};
    if (!same()) page('条件已变，请重新查看。');
  };
  function visit(returning) {
    page(q[2]);
    const lines = make('div','script');
    for (const x of [first,last]) {
      const s = make('section','line');
      s.append(make('h2','',label(x)), make('blockquote','',x[2]));
      lines.append(s);
    }
    main.append(lines);
    const target = lines.lastChild;
    if (kind === 'trace') {
      const join = sample.after[3][2];
      const tail = make('section','next');
      const marker = !known ? '接的是哪一稿，查不到。' : from === 1 ?
        '接第 1 稿，与上句相连。' : '接第 2 稿，不是上面这句。';
      tail.append(make('p','note',marker),make('blockquote','',join));
      main.append(tail);
      if (!known) return;
      const inspect = button('对读当时两句',trace);
      tail.append(inspect);
      if (returning) inspect.focus();
    } else {
      const options = make('div','choices');
      for (const [action, title] of [['redo','换这句'],['more','再接一句']]) {
        const open = button(title, () => preview(action));
        open.setAttribute('aria-label',person+'，'+title);
        open.dataset.which = action;
        options.append(open);
      }
      target.append(options);
      if (returning) options.querySelector(`[data-which=${expected.purpose}]`).focus();
    }
  }
  function preview(action) {
    if (!same() || record.length) return;
    expected = Object.freeze({...expected,purpose:action});
    live = {...expected};
    const candidate = pair[action];
    page(person);
    const redo = action === 'redo';
    const proof = make('div',redo ? 'replace' : 'append');
    proof.append(make('blockquote','',last[2]),make('h2','note',redo ? '换这句 · 原句留作另一稿' : '再接一句 · 原句不变'));
    const site = candidate.site.toUpperCase();
    const route = make('section','route');
    route.append(make('h2','','会话站 '+site+'，不是原发言站 '+last[1]),
      make('p','','未带角色设定。只拟稿，不替她署名。'),make('h3','','会话站会看到：'));
    for (const line of candidate.used) route.append(make('p','item',line));
    const send = button('模拟交给 '+site+' 站拟稿',() => {
      if (!same() || record.length || !send.isConnected || action !== expected.purpose) return;
      record.push({kind:action,to:candidate.site,actor:last[1],text:candidate.used});
      page('只记了一次试交，没改台词。');
    });
    main.append(proof,route,button('回原句，不交',() => visit(true),'return'),send);
  }
  function trace() {
    page('当时的两句 · 只读');
    const prior = make('article','prior');
    const heading = make('h2','reference',person+' · 第 '+from+' 稿');
    const words = make('blockquote','excerpt');
    if (extra) words.append(make('span','preamble',extra));
    words.append(make('span','end',sample.used[2]));
    prior.append(heading,words);
    const middle = make('h2','joint');
    if (start === 'named') middle.append(make('span','repeat',person+' · '));
    middle.append(from === 1 ? '接第 1 稿 · 现用这稿' : '接第 2 稿 · 现用第 1 稿');
    const reply = make('blockquote','following',sample.after[3][2]);
    const back = button('回原处，不换稿',() => visit(true),'return');
    main.append(prior,middle,reply,back);
    if (start !== 'top') {
      focus(middle);
      middle.scrollIntoView({block:'center',behavior:'instant'});
    }
  }
  visit(false);
}

async function run() {
  const browser = await chromium.launch({executablePath:process.env.CHROME_BIN,
    args:['--disable-gpu','--disable-background-networking']});
  const errors = [], metrics = [];
  let returns=0, rejected=0, accepted=0, unproven=0, withdrawn=0;
  try {
    for (const [width,height,size] of sizes) for (const mode of 'ABC') {
      const context = await browser.newContext({viewport:{width,height},offline:true,hasTouch:true,
        reducedMotion:'reduce',serviceWorkers:'block',acceptDownloads:false});
      await context.route('**/*',r => { errors.push('network'); return r.abort(); });
      const p = await context.newPage();
      p.setDefaultTimeout(3500);
      p.on('pageerror',e => errors.push(e.message));
      await p.addStyleTag({path:path.join(__dirname,'stage.css')});
      const load = options => p.evaluate(render,{size,mode,...options});
      const by = name => p.getByRole('button',{name,exact:true});
      const ledger = () => p.evaluate(() => window.receipts());
      async function check() {
        assert(await p.evaluate(() => {
          const controls = [...document.querySelectorAll('button')];
          return controls.every(b => b.offsetHeight>=48 && b.offsetWidth>=48) &&
            [document.documentElement,document.querySelector('main'),...controls].every(el => el.scrollWidth<=el.clientWidth+1);
        }),mode+':'+width);
      }
      for (const kind of ['redo','more']) for (const twin of [false,true]) {
        const suffix = twin ? '-twins' : '';
        const pair = {redo:trials['redo'+suffix], more:trials['more'+suffix]};
        assert.deepEqual(pair.redo.before,pair.more.before);
        const sample = pair[kind];
        const who = twin ? '阿芜 · 南市渡工' : '雪照 · 守灯人';
        const enter = by(who+'，'+(kind === 'redo' ? '换这句' : '再接一句'));
        const send = by('模拟交给 D 站拟稿');
        await load({kind,sample,pair});
        await check();
        await enter.tap();
        await check();
        assert.deepEqual(await p.locator('.item').allTextContents(),sample.used);
        assert.equal(await p.locator('.note').innerText(),kind === 'redo' ? '换这句 · 原句留作另一稿' : '再接一句 · 原句不变');
        assert.equal(await p.locator('.route h2').innerText(),'会话站 D，不是原发言站 '+sample.before[2][1]);
        await by('回原句，不交').tap();
        assert(await enter.evaluate(el => el === document.activeElement));
        assert.deepEqual(await ledger(),[]);
        returns++;
        for (const change of [{version:2},{preceding:2},{branch:2},{actor:'N'},{purpose:'整轮'},
                              {dest:'n'},{settings:2},{request:2},{disclose:false},{read:false},{}]) {
          await enter.tap();
          await send.scrollIntoViewIfNeeded();
          const pos = await send.boundingBox();
          await p.mouse.move(pos.x+pos.width/2,pos.y+pos.height/2);
          await p.mouse.down();
          await p.evaluate(x => window.advance(x),change);
          if (Object.keys(change).length) {
            assert.equal(await p.locator('blockquote,.item,button').count(),0);
            withdrawn++;
          }
          await p.mouse.up();
          const recorded = await ledger();
          if (Object.keys(change).length) {assert.deepEqual(recorded,[]); rejected++;}
          else {
            assert.deepEqual(recorded,[{kind,to:'d',actor:twin?'S':'L',text:sample.used}]);
            accepted++;
          }
          await load({kind,sample,pair});
        }
      }
      // Provenance is explicitly supplied by the experiment, never reconstructed from names or words.
      for (const [test,from] of [['before',1],['after',2],['during',2]]) {
        const sample = trials['switch-'+test];
        await load({kind:'trace',sample,known:false});
        await check();
        assert.equal(await p.locator('.note').innerText(),'接的是哪一稿，查不到。');
        assert.equal(await p.locator('button').count(),0);
        unproven++;
        const opening = '我见船夫把绳子卷好，挂在舷边。今夜的雾一时散不开，灯光只能照到木板的尽头。';
        for (const extra of ['',opening.repeat(4)]) for (const start of ['top','joint','named']) {
          await load({kind:'trace',sample,known:true,from,start,extra});
          const open = by('对读当时两句');
          await open.tap();
          await check();
          assert.equal(await p.locator('.excerpt').textContent(),extra+sample.used[2]);
          assert.equal(await p.locator('.following').textContent(),sample.after[3][2]);
          const measure = await p.evaluate(() => {
            const seen = s => {
              const el=document.querySelector(s);
              if (!el) return false;
              const range=document.createRange();
              range.selectNodeContents(el);
              return [...range.getClientRects()].every(b => b.top>=-1 && b.bottom<=innerHeight+1);
            };
            const junction = seen('.end') && seen('.joint') && seen('.following');
            return [seen('.reference'),junction,junction && (seen('.reference') || seen('.repeat'))];
          });
          metrics.push([mode,width,test,!!extra,start,...measure]);
          await by('回原处，不换稿').tap();
          assert(await open.evaluate(el => el === document.activeElement));
          assert.deepEqual(await p.locator('blockquote').allTextContents(),sample.after.slice(1).map(x => x[2]));
          assert.deepEqual(await ledger(),[]);
          returns++;
        }
      }
      await context.close();
    }
    assert.deepEqual(errors,[]);
    console.log('trial totals',JSON.stringify({returns,rejected,withdrawn,accepted,unproven}));
    for (const extended of [false,true]) for (const at of ['top','joint','named']) {
      const hits = metrics.filter(x => x[3]===extended && x[4]===at);
      console.log(extended?'extended':'short',at,hits.length,'title',hits.filter(x => x[5]).length,
        'joint',hits.filter(x => x[6]).length, 'with name',hits.filter(x => x[7]).length,
        'by window',sizes.map(([w]) => hits.filter(x => x[1]===w && x[7]).length));
    }
  } finally { await browser.close(); }
}
run().catch(e => {console.error(e);process.exitCode=1;});
