// NODE_PATH and CHROME_BIN as in ../56-stage.md. Optional --play for a full browser.
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {chromium} = require('playwright-core');
const {seed, desk} = require('./desk.cjs');
const mount = require('./leaf.cjs');
const play = process.argv.includes('--play');
const scratch = [], errors = [], metrics = [], shortened = [];
const fresh = () => { const dir = seed(); scratch.push(dir); return dir; };
const list = dir => fs.readdirSync(dir + '/desk').sort();
const read = (dir, file = 'draft') => fs.readFileSync(`${dir}/desk/${file}`, 'utf8');
const draft = dir => JSON.parse(read(dir));
const site = dir => dir + '/desk';
const open = () => chromium.launch({executablePath: process.env.CHROME_BIN,
  args: ['--disable-gpu', '--disable-background-networking'], headless: !play});

async function sheet(browser, which, service) {
  const {mode, width, height, font} = which;
  const context = await browser.newContext({viewport: {width, height}, hasTouch: true,
    offline: true, reducedMotion: 'reduce', serviceWorkers: 'block', acceptDownloads: false});
  await context.route('**/*', route => { errors.push('request'); return route.abort(); });
  const page = await context.newPage();
  page.setDefaultTimeout(4000);
  page.on('pageerror', error => errors.push(error.message));
  await page.exposeFunction('atDesk', service.act);
  await page.addStyleTag({path: path.join(__dirname, 'jacket.css')});
  await page.evaluate(px => document.documentElement.style.setProperty('--body', `${px}px`), font);
  await page.evaluate(mount, mode);
  const text = id => page.locator('#' + id).textContent();
  async function at(stage) {
    await page.locator(`article[data-page="${stage}"]`).waitFor();
    const data = await page.evaluate(() => {
      const main = document.querySelector('main');
      const roots = [document.documentElement, main, ...document.querySelectorAll('dialog[open]')];
      const buttons = [...document.querySelectorAll('button')].filter(b => b.offsetHeight);
      const small = buttons.filter(b => b.offsetHeight < 48 || b.offsetWidth < 48);
      return {extra: Math.max(...roots.map(el => el.scrollWidth - el.clientWidth)), small: small.map(b => b.id)};
    });
    assert.deepEqual(data, {extra: 0, small: []}, `${JSON.stringify(which)} ${stage} ${JSON.stringify(data)}`);
  }
  async function tap(id, stage) {
    await page.locator('#' + id).tap();
    if (stage) await at(stage);
  }
  async function set(mode, stage) {
    await tap(mode, stage);
    assert.equal(await page.locator('html').getAttribute('data-mode'), mode);
  }
  async function geometry(key, into = metrics) {
    const dim = await page.evaluate(() => {
      const area = document.querySelector('main').getBoundingClientRect();
      const top = document.getElementById('original').closest('.row').getBoundingClientRect().top;
      const words = document.getElementById('payload').closest('.slip').getBoundingClientRect().bottom;
      const end = document.getElementById('put').closest('.buttons').getBoundingClientRect().bottom;
      const shown = bottom => +(top >= area.top && bottom <= area.bottom);
      return {words:shown(words), all:shown(end), possible:+(end - top <= area.height),
        span:Math.ceil(end - top), available:Math.floor(area.height)};
    });
    assert.equal(await page.locator('article').getAttribute('data-layout'), key);
    into.push({key, width:which.width, mode:which.mode, scope:which.scope, ...dim});
  }
  return {page, text, at, set, tap, geometry, close: () => context.close()};
}

const panels = [{width: 390, height: 844, font: 18}, {width: 320, height: 568, font: 24},
  {width: 640, height: 360, font: 20}];
const next = key => ({A:'B', B:'C', C:'A'})[key];

// Separate service-level tests. Never inject a result into a browser to pass a case.
function challenge() {
  const trials = [];
  for (const fault of ['other', 'note', 'cancel', 'superseded', 'edition', 'decision', 'unsealed',
                       'readonly', 'denied', 'expired', 'edit', 'newer', 'copy-only', 'lost',
                       'cancel-write', 'new-proof', 'withdraw', 'before-write', 'occupied', 'wrong', 'retry']) {
    const dir = fresh(), rights = {independent:true, output:true};
    const {act} = desk(site(dir), rights);
    const source = patch => fs.writeFileSync(site(dir)+'/notice',
      JSON.stringify({...JSON.parse(read(dir,'notice')), ...patch}));
    const only = (...names) => assert.deepEqual(list(dir), names.sort(), fault);
    const reject = out => assert.equal(out.page, 'stop', fault);
    const ask = act('home');
    assert.equal(act('ask', {question:ask.question}).page,'answer');
    const a = act('pick',{i:1,scope:'both'});
    assert.equal(a.text, '北厅今晚八点入场。请从西门验票。');
    switch (fault) {
      case 'other': reject(act('pick',{i:0,scope:'both'})); break;
      case 'note': reject(act('pick',{i:2,scope:'both'})); break;
      case 'cancel': act('home'); break;
      case 'superseded': act('pick',{i:1,scope:'entry'}); break;
      case 'edition': source({edition:8}); break;
      case 'decision': source({decision:3}); break;
      case 'unsealed': source({sealed:false}); break;
      case 'readonly': source({keep:null}); break;
      case 'denied': rights.independent=false; break;
    }
    const kept = act('keep',a);
    if (['other','note','cancel','superseded','edition','decision','unsealed','readonly','denied'].includes(fault)) {
      reject(kept); only('notice'); trials.push(fault); continue;
    }
    assert.equal(kept.w.text, a.text);
    const text = '北厅今晚八点入场。请从东门验票。';
    assert.equal(act('save',{rev:1,text}).w.text, text);
    if (fault === 'expired') {
      rights.independent=false;
      for (const op of ['home','proof','save']) {
        const result = act(op,{rev:2,text:a.text}); reject(result);
        assert.ok(!JSON.stringify(result).includes('北厅'));
      }
    } else if (fault === 'edit') {
      assert.ok(act('save',{rev:2,text:text.replace('。','！')}).problem);
    } else if (fault === 'newer') {
      reject(act('save',{rev:1,text:a.text}));
    } else {
      if (fault === 'copy-only') rights.output=false;
      if (fault === 'lost') source({readable:false});
      const offer = act('proof',{rev:2});
      assert.equal(offer.original, fault === 'lost' ? null : a.text);
      assert.equal(!!offer.id, fault !== 'copy-only');
      switch (fault) {
        case 'cancel-write': act('home'); break;
        case 'new-proof': act('proof',{rev:2}); break;
        case 'withdraw': rights.output=false; break;
        case 'before-write': source({readable:false}); break;
        case 'occupied': fs.writeFileSync(site(dir)+'/out.txt','keep',{flag:'wx'}); break;
      }
      const answer = act('put',offer);
      if (['wrong','retry','lost'].includes(fault)) {
        assert.equal(answer.page,'written');
        if (fault === 'wrong') fs.writeFileSync(site(dir)+'/out.txt', a.text);
        if (fault === 'retry') reject(act('put', offer));
        const result = act('read',{rev:2});
        assert.equal(result.same, fault !== 'wrong');
        assert.equal(result.text, fault === 'wrong' ? null : text);
      } else reject(answer);
    }
    if (fault === 'occupied') assert.equal(read(dir,'out.txt'),'keep');
    if (!['occupied','wrong','retry','lost'].includes(fault)) only('notice','draft');
    assert.equal(draft(dir).text, text);
    trials.push(fault);
  }
  console.log('separate checks:', trials.length, trials.join(' '));
}

async function take(browser, row) {
  const {mode, scope} = row, dir = fresh(), service = desk(site(dir));
  const note = read(dir, 'notice'), both = scope === 'both';
  const original = both ? '北厅今晚八点入场。请从西门验票。' : '北厅今晚八点入场。';
  const changed = both ? '北厅今晚八点入场。请从东门验票。' : '北厅今晚八点进场。';
  const cursor = both ? 12 : 7;
  const ui = await sheet(browser, row, service);
  const {text, tap, set, page, at, geometry} = ui;
  await at('start');
  assert.equal(await text('question'), '北厅今晚八点开演吗？');
  if (!both) {
    await tap('counter');
    for (const [id, hour, result] of [['m120','4.5','少了 25%'], ['m60','9','多了 50%'], ['m0','未知','还不知道']]) {
      await tap(id, 'start');
      assert.equal(await text('hour'), hour);
      assert.ok((await text('rate')).includes(result));
    }
    await tap('back');
    assert.equal(service.count(), 0);
  }
  await tap('ask', 'answer');
  assert.equal(await text('bill'), '入场八点开演未写');
  await tap('leave', 'away');
  await tap('resume', 'answer');
  await tap('origin', 'origin');
  assert.equal(await text('line0'), await text('line1'));
  assert.equal(await page.locator('.row:has(#line0) button,.row:has(#line2) button').count(), 0);
  await tap(both ? 'entry' : 'both', 'pick');
  assert.notEqual(await text('sample'), original);
  await tap('drop', 'answer');
  assert.deepEqual(list(dir), ['notice']);
  await tap('origin', 'origin');
  await tap(scope, 'pick');
  assert.equal(await text('sample'), original);
  assert.equal(await page.locator('#passage mark').textContent(), original);
  await set(next(mode), 'pick');
  assert.equal(await text('sample'), original);
  await set(mode, 'pick');
  await tap('keep', 'desk');
  assert.equal(await text('current'), original);
  assert.equal(draft(dir).ref.i, 1);
  assert.equal(draft(dir).ref.end, original.length);
  await tap('edit', 'edit');
  const input = page.locator('#editor');
  await input.fill('撤销这句话');
  await tap('save');
  await page.locator('#explain').getByText(/一次只换/).waitFor();
  await tap('cancel', 'desk');
  assert.equal(draft(dir).text, original);
  await tap('edit', 'edit');
  await input.press('Home');
  await input.press('Control+Home');
  for (let i = 1; i < cursor; i++) await input.press('ArrowRight');
  await input.press('Shift+ArrowRight');
  assert.deepEqual(await input.evaluate(b => [b.selectionStart, b.selectionEnd]), [cursor-1, cursor]);
  await set(next(mode), 'edit');
  assert.deepEqual(await input.evaluate(b => [b.selectionStart, b.selectionEnd]), [cursor-1, cursor]);
  await input.focus();
  await page.keyboard.insertText(changed[cursor-1]);
  await set(mode, 'edit');
  assert.equal(await input.inputValue(), changed);
  assert.equal(draft(dir).text, original);
  await tap('save', 'desk');
  assert.equal(await text('current'), changed);
  assert.equal(draft(dir).cursor, cursor);
  await tap('leave', 'away');
  await set(next(mode), 'away');
  await tap('resume', 'desk');
  assert.equal(await text('current'), changed);
  await set(mode, 'desk');
  await tap('proof', 'proof');
  assert.equal(await text('original'), original);
  assert.equal(await text('payload'), changed);
  assert.equal(await page.locator('#original mark').textContent(), original[cursor-1]);
  assert.equal(await page.locator('#payload mark').textContent(), changed[cursor-1]);
  assert.equal(await page.locator('#rewrite').count(), 0);
  await geometry('adaptive');
  if (row.width === 320) {
    const resize = async height => {
      await page.setViewportSize({width:row.width,height});
      await page.evaluate(() => new Promise(done => requestAnimationFrame(() => requestAnimationFrame(done))));
      await at('proof');
    };
    await resize(350);
    await geometry('adaptive', shortened);
    await page.locator('#cancel').scrollIntoViewIfNeeded();
    assert.equal(await text('payload'), changed);
    assert.deepEqual(list(dir), ['draft','notice']);
    await resize(row.height);
  }
  await tap('layout', 'proof');
  assert.equal(await text('original'), original);
  assert.equal(await text('rewrite'), changed);
  assert.equal(await text('payload'), changed);
  assert.equal(await page.locator('#rewrite mark').textContent(), changed[cursor-1]);
  await geometry('repeat');
  await tap('layout', 'proof');
  assert.equal(await text('payload'), changed);
  assert.equal(await page.locator('#payload mark').textContent(), changed[cursor-1]);
  await geometry('unified');
  await tap('cancel', 'desk');
  assert.deepEqual(list(dir), ['draft','notice']);
  assert.equal(read(dir, 'notice'), note);
  await tap('detach', 'desk');
  assert.equal(service.count(), 1);
  assert.deepEqual(list(dir), ['draft']);
  assert.equal(fs.readFileSync(dir + '/removed','utf8'), note);
  assert.deepEqual(draft(dir), {ref:{edition:7,decision:1,i:1,end:original.length},
    rev:2, text:changed, cursor, changed:[cursor-1]});
  await ui.close();
  return {row, dir, changed, cursor};
}

async function reopen(browser, {row, dir, changed, cursor}) {
  const service = desk(site(dir));
  const ui = await sheet(browser, row, service);
  const {text, tap, set, page, at} = ui;
  await at('desk');
  assert.equal(await text('current'), changed);
  assert.match(await text('availability'), /原件不可查/);
  await tap('edit','edit');
  const box = page.locator('#editor');
  assert.equal(await box.evaluate(b => b.selectionStart), cursor);
  await box.press('Shift+ArrowLeft');
  await page.keyboard.insertText('南');
  assert.notEqual(await box.inputValue(), changed);
  await tap('cancel','desk');
  await tap('proof','proof');
  assert.equal(await page.locator('#original').count(), 0);
  assert.match(await text('lost'), /不可查/);
  await set(next(row.mode),'proof');
  assert.equal(await text('payload'), changed);
  await tap('put','written');
  assert.match(await page.locator('article h1').textContent(), /还没核对/);
  assert.deepEqual(fs.readFileSync(site(dir) + '/out.txt'), Buffer.from(changed, 'utf8'));
  await tap('read','read');
  assert.equal(await text('actual'), changed);
  await tap('resume','desk');
  assert.equal(await text('current'), changed);
  assert.deepEqual(list(dir), ['draft','out.txt']);
  assert.equal(service.count(), 0);
  await ui.close();
}

// Manual, terminal-driven access to the very same DOM on a host without a display.
async function walk(browser) {
  const dir = fresh();
  const boot = mode => sheet(browser, {...panels[0], mode}, desk(site(dir)));
  let ui = await boot('A');
  async function show() {
    await ui.page.locator('main[aria-busy="false"]').waitFor();
    const here = await ui.page.evaluate(() => {
      const root = document.querySelector('dialog[open]') || document.body;
      const buttons = [...root.querySelectorAll('button')].filter(b => b.offsetHeight);
      return {ids:buttons.map(b => b.id), keys:buttons.map(b => `${b.id}=${b.innerText}`),
        view:root.innerText, edit:document.querySelector('textarea')?.value};
    });
    console.log('\n' + here.view);
    if (here.edit !== undefined) console.log('= 后接完整改稿，当前：' + here.edit);
    console.log(here.keys.join('  '));
    return here;
  }
  console.log('输入按钮名；:open 从磁盘重开已存稿；:quit 退出并清理本轮临时文件。');
  let state = await show();
  const lines = require('node:readline').createInterface({input:process.stdin, output:process.stdout});
  try {
    for await (const key of lines) {
      if (key === ':quit') break;
      if (key === ':open' && list(dir).includes('draft')) {
        const mode = await ui.page.locator('html').getAttribute('data-mode');
        await ui.close();
        ui = await boot(mode);
      } else if (state.edit !== undefined && key.startsWith('=')) await ui.page.locator('#editor').fill(key.slice(1));
      else if (state.ids.includes(key)) await ui.tap(key);
      else console.log('此处没有该操作。');
      state = await show();
    }
    assert.deepEqual(errors, []);
  } finally { lines.close(); }
}

async function main() {
  let browser = await open();
  const rows = [];
  try {
    if (process.argv.includes('--walk')) {
      await walk(browser);
      return;
    }
    if (play) {
      const ui = await sheet(browser, {...panels[0], mode:'A'}, desk(site(fresh())));
      await ui.page.waitForEvent('close', {timeout:0});
      return;
    }
    challenge();
    for (const v of panels) for (const mode of 'ABC') for (const scope of ['entry','both']) {
      rows.push(await take(browser, {...v,mode,scope}));
    }
    await browser.close();
    console.log('closed before reload', rows.length);
    browser = await open();
    for (const row of rows) await reopen(browser, row);
    assert.deepEqual(errors, []);
    console.log('offline readbacks', rows.length);
    assert.equal(metrics.length, 3 * rows.length);
    assert.equal(shortened.length, 6);
    console.log('320x350 adaptive fits', shortened.filter(x => x.possible).length,
      'spans', shortened.map(m => m.span).join(','), '/', shortened[0].available);
    for (const {width} of panels) for (const key of ['repeat','unified','adaptive']) {
      const selected = metrics.filter(m => m.width === width && m.key === key);
      const sum = k => selected.reduce((acc, row) => acc + row[k], 0);
      console.log(width, key, 'windows', selected.length, 'words', sum('words'),
        'all', sum('all'), 'possible', sum('possible'), 'spans',
        selected.map(m => m.span).join(','), '/', selected[0].available);
    }
  } finally {
    await browser.close();
  }
}
main().catch(e => {console.error(e);process.exitCode=1;}).finally(() => {
  for (const dir of scratch) fs.rmSync(dir,{recursive:true,force:true});
});
