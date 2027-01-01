// Research fixtures only. With playwright-core available and CHROME_BIN set:
// node 51-probe.cjs. Never reads an installed app or a real conversation.
const assert = require('node:assert/strict');
const {join} = require('node:path');
const {pathToFileURL} = require('node:url');
const {chromium} = require('playwright-core');

async function measure() {
  const browser = await chromium.launch({executablePath: process.env.CHROME_BIN, headless:true,
    args:['--disable-dev-shm-usage','--disable-background-networking','--disable-gpu']});
  try {
    console.log('Chromium',browser.version());
    const errors=[];
    for (const [width,height] of [[320,568],[390,844]]) {
      const page=await browser.newPage({viewport:{width,height}, offline:true, hasTouch:true,
        isMobile:true, reducedMotion:'reduce'});
      page.setDefaultTimeout(5200);
      page.on('pageerror',e=>errors.push(e.message));
      page.on('request',r=>{if(!/^(file|data):/.test(r.url()))errors.push('external request')});
      const load = kind=>page.goto(pathToFileURL(join(__dirname,`51-${kind}.html`)).href);
      const tap = selector=>page.locator(selector).first().tap();
      const read = selector=>page.locator(selector).innerText();
      const doTap = name=>tap(`[data-do="${name}"]`);
      const run = name=>tap(`[data-run="${name}"]`);
      // The sample has exactly one paragraph beginning with 四点半.
      const position = center=>page.evaluate(center=>{
        const find=q=>document.querySelector(q), pane=find('.scroller');
        const start=find('#light+p').firstChild, range=document.createRange();
        if (!start.data.startsWith('四点半')) throw new Error('changed paragraph');
        range.setStart(start,0); range.setEnd(start,3);
        const top=Math.max(pane.getBoundingClientRect().top,find('.header').getBoundingClientRect().bottom);
        const bottom=pane.getBoundingClientRect().bottom;
        if(center)pane.scrollBy({top:range.getBoundingClientRect().top-top-35,behavior:'instant'});
        const r=range.getBoundingClientRect();
        const period=start.data.indexOf('。');if(period<3)throw new Error('changed sentence');
        range.setEnd(start,period+1);
        const sentence=range.getBoundingClientRect();
        return [Math.round(pane.scrollTop),Math.round(r.top-top),r.top>=top && r.bottom<=bottom,
          Math.round(bottom-sentence.bottom)];
      },center);
      for(let m=0;m<3;m++){
        await load('daily');await doTap('setmode'+m);await doTap('v1');
        assert.match(await read('.answer'),/07:20/);
        await tap('.signature [data-do="to1"]');await doTap('section2');
        assert.match(await read('.dossier'),/桥西/);
        await doTap('section1');await tap('.dossier .feature');
        const start=await position(true);assert.ok(start[2]);
        await doTap('fontsize');await doTap('fontsize');
        const large=await position(false);
        const reset=await position(true);assert.ok(reset[2]);
        await doTap('setmode'+((m+1)%3));const change=await position(false);
        await doTap('back');await doTap('back');assert.match(await read('.answer'),/07:20/);
        // Contrast: a draft includes Thursday, not the most recently inspected day.
        await load('content');await run('mode'+m);await run('day3');await run('brief');
        await run('who0');await run('review');await run('stash');await run('data');
        await run('day1');await run('mode'+((m+1)%3));assert.match(await read('#readout'),/周二/);
        await run('scene4');assert.match(await read('.memo'),/周四多了 23/);
        assert.match(await read('h1'),/已备好/);
        console.log(width,'ABC'[m],JSON.stringify({start,large,reset,change}),'reply1 draftThu');
      }
      await page.close();
    }
    assert.deepEqual(errors,[]);
  } finally {await browser.close()}
}
measure().catch(e=>{console.error(e);process.exitCode=1});
