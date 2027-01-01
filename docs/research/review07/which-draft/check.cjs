'use strict';
// Local headless Chromium, no HTTP. --walk uses these same controls one at a time.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {chromium} = require('playwright-core');
const {seed,desk} = require('../my-line/desk.cjs');
const leaf = require('../my-line/leaf.cjs');
const {mailbox} = require('./post.cjs');
const margin = require('./margin.cjs');
const scratch = [], errors = [], geometry = [], holds = [];
const east = '北厅今晚八点入场。请从东门验票。', south = east.replace('东','南');
const expected = '八点是入场时间，未写开演时间。';
const screens = [[390,844,18],[320,568,24],[640,360,20]];
const launch = () => chromium.launch({executablePath:process.env.CHROME_BIN,
  args:['--disable-gpu','--disable-background-networking']});
const sample = (mode, screen, route) => {
  const tmp = seed();
  scratch.push(tmp);
  const dir = `${tmp}/desk`, attempts = [];
  const rights = {independent:true, output:false, review:true, keep:true, append:true, grant:1};
  const box = () => mailbox(dir, rights, (id,packet) => attempts.push({id,packet}));
  const file = name => fs.readFileSync(`${dir}/${name}`, 'utf8');
  const draft = () => JSON.parse(file('draft'));
  return {dir,mode,screen,route,attempts,rights,box,file,draft};
};

async function view(browser, row, old = false, notice = 'short') {
  const {mode, screen:[width,height,font], dir} = row;
  const ctx = await browser.newContext({viewport:{width,height},hasTouch:true,offline:true,
    serviceWorkers:'block',acceptDownloads:false,reducedMotion:'reduce'});
  await ctx.route('**/*', route => { errors.push('request'); return route.abort(); });
  const page = await ctx.newPage();
  page.on('pageerror',e => errors.push(e.message));
  page.setDefaultTimeout(3600);
  const agent = old ? desk(dir,row.rights) : row.box();
  await page.exposeFunction(old ? 'atDesk' : 'post',agent.act);
  for (const f of old ? ['../my-line/jacket.css'] : ['../my-line/jacket.css','margin.css'])
    await page.addStyleTag({path:path.join(__dirname,f)});
  await page.evaluate(size => document.documentElement.style.setProperty('--body',size+'px'),font);
  if (old) await page.evaluate(leaf,mode);
  else await page.evaluate(margin,{mode,notice});
  const el = key => page.locator('#'+key);
  const text = key => el(key).textContent();
  const visible = key => el(key).isVisible();
  const idle = () => page.locator('main[aria-busy="false"]').waitFor();
  async function check(key) {
    await idle();
    if (key) await el(key).waitFor();
    const layout = await page.evaluate(() => {
      const main = document.querySelector('main');
      const small = Array.from(document.querySelectorAll('button')).filter(b => b.offsetWidth &&
        (b.offsetWidth < 48 || b.offsetHeight < 48)).map(b => b.id);
      const extra = [main,document.documentElement].some(x => x.scrollWidth > x.clientWidth);
      return {extra,small};
    });
    assert.deepEqual(layout,{extra:false,small:[]});
  }
  const tap = async (key, next) => { await el(key).tap(); await check(next); };
  async function type(was, to) {
    const input = el(old ? 'editor' : 'pen');
    const i = (await input.inputValue()).indexOf(was);
    assert.ok(i >= 0);
    await input.focus();
    await input.evaluate((p,i) => p.setSelectionRange(i,i+1,'backward'),i);
    await page.keyboard.insertText(to);
  }
  const announce = () => page.evaluate(() => window.arrived());
  const layout = () => el('letter').getAttribute('data-layout');
  const layoutTo = async target => {
    if (await layout() !== target) await tap('switch','whose');
    assert.equal(await layout(),target);
  };
  const mark = () => page.evaluate(() => {
    const p = document.querySelector('#pen');
    return [document.activeElement.id,p.value,p.selectionStart,p.selectionEnd,p.selectionDirection,
      p.scrollTop,document.querySelector('main').scrollTop];
  });
  return {page,el,text,visible,idle,check,tap,type,mark,announce,layout,layoutTo,agent,close:() => ctx.close()};
}

// Re-enter through the original question and edit control for every row. No text
// fixture or prebuilt file is substituted at the transition between the two studies.
async function start(browser,row) {
  const {file,draft,dir} = row;
  const f = await view(browser,row,true);
  for (const step of ['ask','origin','both','keep','edit']) await f.tap(step);
  await f.type('西','东');
  await f.tap('save','detach');
  assert.equal(await f.text('current'),east);
  await f.tap('detach','availability');
  assert.match(await f.text('availability'),/不可查/);
  assert.equal(f.agent.count(),1);
  await f.close();
  assert.deepEqual(fs.readdirSync(dir),['draft']);
  const original = draft();
  assert.equal(original.rev,2);
  assert.equal(original.text,east);
  row.box().link();
  const {owner,...linked} = draft();
  assert.ok(owner);
  assert.deepEqual(linked,original);
  assert.ok(!file('draft').includes('西门'));
  return view(browser,row);
}

function once(row) {
  assert.equal(row.attempts.length,1);
  assert.deepEqual(row.attempts[0].packet,{recipient:'校读助手',purpose:'只看这段，八点能认作开演时间吗？',text:east});
}
async function issue(browser,row) {
  const u = await start(browser,row);
  const keep = ['south','same-again'].includes(row.route);
  row.keep = keep;
  await u.tap('review','give');
  await u.tap('decline','pen');
  assert.equal(row.attempts.length,0);
  if (keep) await u.tap('copy');
  await u.tap('review','give');
  assert.equal(await u.text('sample'),east);
  await u.tap('give','lookup');
  once(row);
  assert.equal(JSON.parse(row.file('mail')).past,keep ? east : null);
  await u.tap('lookup','again');
  assert.match(await u.text('answer'),/不确定助手是否收到/);
  assert.equal(await u.visible('preview'),false);
  await u.tap('back','pen');
  if (row.route.startsWith('same-')) {
    await u.type('东','南');
    await u.tap('save','lookup');
    assert.equal(row.draft().text,south);
    await u.type('南','东');
    await u.tap('save','lookup');
    assert.equal(row.draft().rev,4);
    assert.equal(row.draft().text,east);
  }
  row.sealed = [row.file('draft'),row.file('mail')];
  await u.close();
}

// Native mouse down/up through the browser. Sample near the upper edge and at the
// centre separately. The actual press uses the first coordinate.
async function hold(u,id) {
  await u.el(id).evaluate(b => b.scrollIntoView({block:'center'}));
  const rect = await u.el(id).boundingBox();
  const height = (await u.el('signal').boundingBox())?.height;
  const x = rect.x + rect.width/2, y = rect.y+8, mid = rect.y+rect.height/2;
  const hits = () => u.page.evaluate(([x,y,mid]) => [y,mid].map(v => document.elementFromPoint(x,v)?.id), [x,y,mid]);
  assert.deepEqual(await hits(),[id,id]);
  await u.page.mouse.move(x,y);
  await u.page.mouse.down();
  return async () => {
    const after = await hits(), delta = (await u.el(id).boundingBox()).y-rect.y;
    await u.page.mouse.up();
    await u.check();
    return {height,delta,edge:after[0] === id,middle:after[1] === id,opened:await u.visible('letter')};
  };
}
async function deliver(browser,u,row) {
  const id = row.attempts[0].id, which = row.route;
  assert.equal(u.agent.arrive('not-this-record'),false);
  if (which === 'unknown') return;
  const deliverOnce = () => {
    assert.equal(u.agent.arrive(id),true);
    assert.equal(u.agent.arrive(id),false);
  };
  if (which === 'same-again') {
    // Three read-only views of the SAME attempt. Only the status line changes.
    const plain = await view(browser,row,false,'flow'), grid = await view(browser,row,false,'reserved');
    const loose = await hold(plain,'lookup'), firm = await hold(grid,'lookup'), quick = await hold(u,'lookup');
    deliverOnce();
    await plain.announce();
    await grid.announce();
    await u.announce();
    const flow = await loose(), reserved = await firm(), short = await quick();
    holds.push({mode:row.mode,width:row.screen[0],flow,reserved,short});
    for (const {height,...result} of [reserved,short])
      assert.deepEqual(result,{delta:0,edge:true,middle:true,opened:true});
    await plain.close();
    await grid.close();
    await u.tap('back','pen');
  } else if (which === 'south') {
    await u.type('东','南');
    const release = await hold(u,'save');
    deliverOnce();
    await u.announce();
    const {height,...result} = await release();
    assert.deepEqual(result,{delta:0,edge:true,middle:true,opened:false});
    assert.equal(row.draft().text,south);
  } else if (which === 'race') {
    await u.tap('lookup','again');
    const previous = await u.text('answer');
    const release = await hold(u,'again');
    deliverOnce();
    await u.announce();
    assert.match(await u.text('by'),/记录有变/);
    assert.equal(await u.text('answer'),previous);
    assert.equal(await u.visible('preview'),false);
    const {height,...result} = await release();
    assert.deepEqual(result,{delta:0,edge:true,middle:true,opened:true});
    assert.equal(await u.text('answer'),expected);
    assert.equal(await u.visible('choose'),false);
    await u.tap('back','pen');
  } else {
    if (which === 'still') await u.type('东','南');
    await u.el('pen').focus();
    await u.el('pen').evaluate(p => p.setSelectionRange(11,13,'backward'));
    const selection = await u.mark();
    assert.deepEqual(selection.slice(0,5),['pen',which === 'still' ? south : east,11,13,'backward']);
    deliverOnce();
    await u.announce();
    assert.deepEqual(await u.mark(),selection);
    assert.equal(await u.visible('letter'),false);
    if (which === 'still') {
      await u.el('lookup').evaluate(b => b.scrollIntoView({block:'nearest'}));
      const before = await u.mark();
      await u.tap('lookup','whose');
      assert.equal(await u.visible('preview'),false);
      assert.match(await u.text('boundary'),/没存/);
      await u.layoutTo('whole');
      assert.equal(await u.text('now'),south);
      assert.equal(await u.visible('preview'),false);
      await u.tap('back','pen');
      assert.deepEqual(await u.mark(),before);
      assert.equal(row.draft().text,east);
      await u.type('南','东'); // matches the disk again, still inside an open edit
      await u.tap('lookup','whose');
      assert.equal(await u.visible('preview'),false);
      await u.tap('back','pen');
      assert.equal(await u.el('pen').inputValue(),east);
      await u.tap('reset','lookup');
    }
  }
}

async function measure(u,row,layout) {
  const out = await u.page.evaluate(() => {
    const box = id => document.getElementById(id).getBoundingClientRect();
    const layout = document.querySelector('#letter').dataset.layout;
    const area = document.querySelector('main').getBoundingClientRect();
    const top = box(layout === 'near' ? 'mine' : 'whose').top;
    const end = box('boundary').bottom;
    const first = top >= area.top-1;
    const pen = document.querySelector('#pen');
    const clipped = layout === 'near' && pen.scrollHeight > pen.clientHeight;
    return {layout,span:Math.ceil(end-top),fit:!clipped && first && end <= area.bottom,
      choices:!clipped && first && box('options').bottom <= area.bottom,clipped};
  });
  assert.equal(out.layout,layout);
  geometry.push({mode:row.mode,width:row.screen[0],route:row.route,first:layout === row.first,...out});
}
async function returnTo(browser,row) {
  const u = await view(browser,row);
  const {route,file,draft} = row;
  assert.deepEqual([file('draft'),file('mail')],row.sealed);
  await deliver(browser,u,row);
  const rev = route === 'south' ? 3 : route.startsWith('same-') ? 4 : 2;
  assert.equal(draft().rev,rev);
  const before = [file('draft'),file('mail')];
  assert.equal(await u.el('pen').inputValue(),draft().text);
  await u.tap('lookup','whose');
  assert.equal(await u.text('whose'),`问的是第 2 稿　／　已存第 ${rev} 稿`);
  assert.equal(await u.text('old'),row.keep ? east : '');
  if (!row.keep) assert.match(await u.text('held'),/不可查/);
  if (route === 'unknown') {
    await u.tap('again','whose');
    assert.match(await u.text('answer'),/不确定助手是否收到/);
  } else assert.equal(await u.text('answer'),expected);
  const can = route === 'still' || route === 'race';
  assert.equal(await u.visible('preview'),can);
  if (rev > 2) assert.match(await u.text('boundary'),/不沿用/);
  row.first = await u.layout();
  await u.layoutTo('near');
  await measure(u,row,'near');
  await u.layoutTo('whole');
  assert.equal(await u.text('now'),draft().text);
  assert.equal(await u.visible('preview'),can);
  await measure(u,row,'whole');
  await u.tap('switch','whose');
  await u.tap('back','pen');
  await u.tap('lookup','whose');
  assert.deepEqual([file('draft'),file('mail')],before);
  if (!can) {
    assert.ok(row.box().act('append',{rev}).issue);
    await u.tap('back','pen');
    assert.deepEqual([file('draft'),file('mail')],before);
  } else {
    await u.tap('preview','decline');
    assert.equal(await u.text('sample'),east+'\n'+expected);
    await u.tap('decline','pen');
    assert.deepEqual([file('draft'),file('mail')],before);
    await u.tap('lookup','preview');
    await u.tap('preview','choose');
    if (route === 'race') {
      // A separate save after the user has seen the exact proof, before confirmation.
      const writer = desk(row.dir,row.rights);
      assert.equal(writer.act('save',{rev:2,text:south}).w.rev,3);
      assert.equal(writer.act('save',{rev:3,text:east}).w.rev,4);
      const now = file('draft');
      await u.tap('choose','failure');
      assert.match(await u.text('failure'),/没有写入/);
      assert.equal(file('draft'),now);
      assert.equal(draft().chosen,undefined);
      await u.tap('reopen','lookup');
      await u.tap('lookup','whose');
      assert.match(await u.text('whose'),/已存第 4 稿/);
      assert.equal(await u.visible('preview'),false);
      assert.equal(file('draft'),now);
    } else {
      await u.tap('choose','pen');
      assert.equal(draft().rev,3);
      assert.equal(draft().text,east+'\n'+expected);
      assert.equal(draft().chosen,row.attempts[0].id);
      await u.tap('lookup','whose');
      assert.match(await u.text('boundary'),/已另行/);
      assert.equal(await u.visible('preview'),false);
    }
    assert.equal(file('mail'),before[1]);
  }
  once(row);
  assert.deepEqual(fs.readdirSync(row.dir).sort(),['draft','mail']);
  await u.close();
  if (route === 'same-again' || route === 'south') {
    // Suppress the old words, or the entire record, without replacing the draft.
    if (route === 'same-again') row.rights.review = false;
    else row.rights.keep = false;
    const v = await view(browser,row);
    assert.equal(await v.el('pen').inputValue(),draft().text);
    assert.ok(await v.el('pen').isEditable());
    assert.equal(await v.visible('review'),false);
    if (route === 'same-again') {
      assert.equal(await v.visible('lookup'),false);
      assert.match(await v.text('why'),/自己的稿还在/);
      assert.ok(v.agent.act('read',{rev}).issue);
      await v.type('东','南');
      await v.tap('reset','pen');
    } else {
      await v.tap('lookup','whose');
      assert.equal(await v.text('old'),'');
      assert.equal(await v.text('answer'),expected);
      assert.equal((await v.page.locator('main').innerText()).includes('东门'),false);
    }
    await v.close();
    assert.deepEqual([file('draft'),file('mail')],before);
    once(row);
  }
}

function summary(rows) {
  console.log('routes',rows.length,'asked',rows.flatMap(r => r.attempts).length,
    'letters',rows.filter(r => JSON.parse(r.file('mail')).reply).length,
    'adopted',rows.filter(r => r.draft().chosen).length);
  for (const [width] of screens) {
    const here = holds.filter(h => h.width === width);
    if (!here.length) continue;
    for (const type of ['flow','reserved','short']) {
      const hits = key => here.filter(h => h[type][key]).length;
      console.log(width,type,'height',here.map(h => h[type].height).join(','),'dy',here.map(h => h[type].delta).join(','),
        'edge/middle/open',hits('edge'),hits('middle'),hits('opened'));
    }
    for (const layout of ['near','whole']) {
      const a = geometry.filter(g => g.width === width && g.layout === layout);
      console.log(width,layout,'n',a.length,'first',a.filter(g => g.first).length,'fit',a.filter(g => g.fit).length,
        'controls',a.filter(g => g.choices).length,'clipped',a.filter(g => g.clipped).length,
        'span',a.map(g => g.span).join(','));
    }
  }
  if (process.argv.includes('--details')) console.log(JSON.stringify({holds,geometry}));
}

async function walk(browser) {
  const row = sample('A',screens[0],'walk');
  let u = await start(browser,row);
  async function show() {
    const data = await u.page.evaluate(() => {
      const b = Array.from(document.querySelectorAll('button,input')).filter(x => x.offsetHeight && !x.disabled);
      const p = document.getElementById('pen');
      return {text:document.body.innerText,keys:b.map(x => x.id),edit:p.offsetHeight ? p.value : null};
    });
    console.log(data.text+'\n控件：'+data.keys.join(' '));
    if (data.edit !== null) console.log('手上：'+data.edit);
    return data.keys;
  }
  console.log('输入按钮名。东／南换字，:open 重开已存稿，:arrive 给回信，:quit 结束。');
  let keys = await show();
  const lines = require('node:readline').createInterface({input:process.stdin,output:process.stdout});
  try {
    for await (const key of lines) {
      if (key === ':quit') break;
      if (key === ':open') { await u.close(); u = await view(browser,row); }
      else if (key === ':arrive') {
        if (u.agent.arrive(row.attempts[0]?.id)) await u.announce();
      } else if (keys.includes(key)) {
        if ('ABC'.includes(key)) row.mode = key;
        await u.tap(key);
      } else if (['东','南'].includes(key) && keys.includes('lookup') && await u.el('pen').isEditable()) {
        const was = key === '南' ? '东' : '南';
        if ((await u.el('pen').inputValue()).includes(was)) await u.type(was,key);
      } else console.log('此处没有该操作。');
      keys = await show();
    }
    assert.deepEqual(errors,[]);
  } finally { lines.close(); await u.close(); }
}
async function main() {
  const rows = [];
  let browser = await launch();
  try {
    if (process.argv.includes('--walk')) return await walk(browser);
    const quick = process.argv.includes('--quick');
    for (const screen of quick ? [screens[1]] : screens) for (const mode of quick ? 'A' : 'ABC')
      for (const route of ['still','south','same-again','same-no-copy','unknown','race']) {
        const row = sample(mode,screen,route);
        await issue(browser,row);
        rows.push(row);
      }
    await browser.close();
    browser = await launch();
    for (const row of rows) {
      try { await returnTo(browser,row); }
      catch (err) { console.error(row.mode,row.screen,row.route); throw err; }
    }
    assert.deepEqual(errors,[]);
    summary(rows);
  } finally { await browser.close(); }
}
main().catch(e => {console.error(e,errors);process.exitCode=1;}).finally(() => {
  for (const dir of scratch) fs.rmSync(dir,{recursive:true,force:true});
});
