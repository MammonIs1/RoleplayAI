'use strict';
// Run from check_voice.py --stage. No route, account, image, storage or model in this test scene.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {chromium} = require('playwright-core');
const scenes = JSON.parse(fs.readFileSync(0, 'utf8'));
assert.deepEqual(scenes.map(s => s.key), ['N', 'S', 'C']);
assert.deepEqual(scenes[0].lines, scenes[1].lines);
const windows = [[390,844,18],[320,568,24],[640,360,20]];

// The caller supplies permission to display a distinguishing word, not the person's private prompt.
// A new entrance and a saved conversation use different identifiers even in this tiny example.
function theatre({mode, font, people, tickets}) {
  const root = document.documentElement;
  root.lang = 'zh-CN';
  root.dataset.mode = mode;
  root.style.setProperty('--body', font + 'px');
  function el(tag, className, text) {
    const node = document.createElement(tag);
    node.className = className;
    if (text) node.textContent = text;
    return node;
  }
  const main = el('main','stage');
  document.body.replaceChildren(main);
  function button(label, go, variant) {
    const node = el('button', variant, label);
    node.type = 'button';
    node.onclick = go;
    return node;
  }
  const captions = {A:'分角本', B:'候船台', C:'首演画报'};
  const cue = item => [item.name, item.cue].filter(Boolean).join(' · ');
  function scene(title, hint) {
    const head = el('header', 'mast');
    head.append(el('span','edition', captions[mode]), el('span','', hint));
    const heading = el('h1','',title);
    heading.tabIndex = -1;
    main.replaceChildren(head, heading);
    main.scrollTop = 0;
    heading.focus({preventScroll:true});
  }
  // Same words, same order and same consequences in all three editions.
  function roll(data, page, focus = '') {
    const saved = page === 'again';
    scene(saved ? '回到哪一场？' : '请谁接第一句？', saved ? '只读旧场' : '本机试排');
    const list = el('div','roles');
    main.append(list);
    for (const item of data) {
      const matches = data.filter(x => cue(x) === cue(item));
      const fixed = matches.length === 1;
      const node = button('', () => saved ? read(item) : preview(item), 'seat');
      node.disabled = !fixed;
      node.setAttribute('aria-label', [saved ? item.title : '', cue(item), fixed ? '' : '缺少区别词'].filter(Boolean).join('，'));
      const label = el('span','actor');
      label.append(el('strong','',item.name), el('span','part',item.cue || (fixed ? '' : '缺少区别词')));
      node.append(label);
      if (saved) node.append(el('span','feature',item.title + (item.quote ? '　' + item.quote : '')));
      else if (item.quote) node.append(el('span','feature',item.quote));
      list.append(node);
      if (focus === item.ref && fixed) node.focus();
    }
    if (data.some(r => !r.cue)) main.append(el('p', 'note', '同名的两位暂时分不清，先补可显示的区别词。'));
  }
  function preview(item) {
    scene(item.name, '尚未开场');
    main.append(el('p','credit',item.cue), el('p','dialogue',item.quote),
      el('p','note','只预看开场。若让这位接话，用甲站，不另记忆。'),
      button('换一位', () => roll(people, 'new', item.ref), 'back'));
  }
  function read(item) {
    scene(item.title, '只读旧场');
    main.append(el('p','credit','场次索引　' + cue(item)));
    const labels = ['预置开场', '我', '旧答 · 署名不明'];
    for (let i=0;i<3;i++) {
      const stanza = el('div', 'stanza');
      stanza.append(el('span','role',labels[i]), el('p','dialogue',item.lines[i]));
      main.append(stanza);
    }
    main.append(button('回场次', () => roll(tickets, 'again', item.ref), 'back'));
  }
  window.roll = page => roll(page === 'again' ? tickets : people, page);
}

async function run() {
  const browser = await chromium.launch({executablePath: process.env.CHROME_BIN,
    args:['--disable-gpu','--disable-background-networking']});
  const errors = [], stats = [];
  try {
    for (const [width,height,font] of windows) for (const mode of 'ABC') {
      const ctx = await browser.newContext({viewport:{width,height}, offline:true, hasTouch:true,
        serviceWorkers:'block', acceptDownloads:false, reducedMotion:'reduce'});
      await ctx.route('**/*', r => { errors.push('unexpected request'); return r.abort(); });
      const page = await ctx.newPage();
      page.setDefaultTimeout(3000);
      page.on('pageerror', e => errors.push(e.message));
      await page.addStyleTag({path:path.join(__dirname,'stage.css')});
      async function measure() {
        const result = await page.evaluate(() => {
          const stage = document.querySelector('main');
          const buttons = [...document.querySelectorAll('button')];
          const last = buttons.at(-1).getBoundingClientRect();
          return {spill:[stage,document.documentElement,...buttons].some(n => n.scrollWidth>n.clientWidth+1),
            short:buttons.some(n => n.offsetWidth < 48 || n.offsetHeight < 48),
            end:Math.ceil(last.bottom), all:last.bottom <= innerHeight && stage.scrollTop === 0};
        });
        assert(!result.spill && !result.short, JSON.stringify({mode,width,result}));
        return result;
      }
      for (const kind of ['names','repeat','distinct','withheld']) {
        const scene = scenes.map(({key,cue,...rest}) => ({...rest,ref:'story-' + key,
          cue:kind === 'distinct' || (kind === 'withheld' && key === 'C') ? cue : ''}));
        const people = scene.map(s => ({name:s.name, cue:s.cue, ref:'actor-' + s.ref.at(-1),
          quote:kind === 'repeat' || kind === 'distinct' ? s.lines[0] : ''}));
        // Independent return order. No lookup by first row, title, present name or text.
        const tickets = [scene[1], scene[2], scene[0]].map(s => ({...s,quote:kind === 'repeat' ? s.lines[0] : ''}));
        await page.evaluate(theatre, {mode, font, people, tickets});
        for (const pageId of ['new', 'again']) {
          await page.evaluate(p => window.roll(p), pageId);
          const seats = page.locator('button.seat');
          const labels = await seats.allTextContents();
          const unique = labels.filter(s => labels.filter(t => t === s).length === 1);
          assert.equal(unique.length, kind === 'distinct' ? 3 : 1);
          const initial = await measure();
          assert.equal(await page.locator('button:disabled').count(), kind === 'distinct' ? 0 : 2);
          if (kind !== 'distinct') {
            if (kind === 'withheld') assert.doesNotMatch(await page.locator('main').innerText(),/北渡|南市/);
            continue;
          }
          // Compare the unchanged subtitle layout with the short-wide stage cue on identical words.
          await page.evaluate(() => document.documentElement.classList.add('fit'));
          const geometry = await measure();
          stats.push([mode,width,pageId,initial.end,initial.all,geometry.end,geometry.all]);
          for (const old of scenes) {
            const word = old.name + ' · ' + old.cue;
            const label = (pageId === 'again' ? old.title + '，' : '') + word;
            const seek = page.getByRole('button',{name:label,exact:true});
            await seek.tap();
            await measure();
            assert.equal(await page.locator('h1').textContent(), pageId === 'again' ? old.title : old.name);
            assert.equal(await page.locator('.credit').textContent(), pageId === 'again' ? '场次索引　' + word : old.cue);
            if (pageId === 'again') {
              assert.deepEqual(await page.locator('.dialogue').allTextContents(), old.lines);
              assert.equal(await page.locator('.role').last().textContent(),'旧答 · 署名不明');
            } else {
              assert.equal(await page.locator('.dialogue').textContent(), old.lines[0]);
              assert.match(await page.locator('.note').textContent(), /甲站，不另记忆/);
            }
            await page.locator('button.back').tap();
            assert.equal(await seek.evaluate(n => n === document.activeElement), true);
          }
          await page.evaluate(() => document.documentElement.classList.remove('fit'));
        }
      }
      await ctx.close();
    }
    assert.deepEqual(errors, []);
    console.log('offline rolls', stats.length*4, 'selected and returned', stats.length*3,
      'distinct rolls fully visible before and after', stats.filter(x => x[4]).length, stats.filter(x => x[6]).length);
    console.log(JSON.stringify(stats));
  } finally { await browser.close(); }
}
run().catch(e => { console.error(e); process.exitCode = 1; });
