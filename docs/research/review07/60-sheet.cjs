// R07-14. Controlled navigation comparison, not Android or a delivery record.
const {chromium}=require('playwright-core');
const assert=require('node:assert/strict');

function draw({split,known}) {
  const $=key=>document.getElementById(key);
  let visit=0,revision=1,now='书社',choice='',writes=0;
  document.documentElement.lang='zh';
  document.body.innerHTML=`<style>
    *{box-sizing:border-box} [hidden]{display:none!important}
    body,dialog{margin:auto;background:#102733;color:#f6f2e5;font:17px/1.44 sans-serif;border:0}
    article{margin:auto;max-width:36em;padding:1em} h1,h2{font:600 21px/1.42 serif;margin:8px 0}
    button{min-height:48px;font:600 16px/1.4 sans-serif;color:#84ecdb;background:none;border:0;text-decoration:underline}
    button:disabled{color:#acc1c0;text-decoration:none} button:focus-visible{outline:2px solid #f6dc76;outline-offset:-3px}
    dialog{width:100%;height:100%;max-height:100%;max-width:640px;padding:0}
    dialog[open]{display:grid;grid-template-rows:auto minmax(0,1fr) auto}dialog::backdrop{background:#061c25}
    header,footer{padding:4px 14px;border-block:1px solid #3e6069}header{display:flex;justify-content:space-between}
    main{overflow:auto;overflow-anchor:none;padding:0 16px}section{padding-block:4px 14px}
    p{margin:6px 0}dl{margin:0;display:grid;grid-template-columns:max-content 1fr;gap:5px 12px}
    dt{color:#c9dcd5}dd{margin:0;overflow-wrap:anywhere}strong{color:#ffda7e}#plan{border-top:2px solid #ffda7e}
    #reason{border-inline-start:3px solid #f7b974;padding-inline-start:8px}#options{display:grid}
    #options button{text-align:start}#note{color:#ffda7e}textarea{display:block;font:inherit;width:100%}
  </style><article><h1>周五读书夜</h1>${'<p>新的简报留到散场后再改。</p>'.repeat(14)}
    <p id="sentence">八点开场，仍待核实。</p><button id="open">查这次去向</button>
    <label>简报<textarea id="draft">日期待定</textarea></label><p id="result"></p>${'<p>不要发通知。</p>'.repeat(10)}</article>
    <dialog id="sheet" aria-label="周五读书夜"><header>
      <button id="past">查这次</button><button id="future">拟下一问</button>
    </header><main id="list">
      <section id="report"><h2 id="r" tabindex="-1">这次　／　八点开场？</h2>
        <dl><dt>会话选用</dt><dd>排期 · 书社　东馆</dd><dt>成功统计</dt><dd>排期 · 书社　西馆</dd></dl>
        <p id="reason"><strong>${known?'东馆拒绝，西馆回答。':'东馆是否接到过？未分记。'}</strong></p>
        <details id="more"><summary>依据与限制</summary><p id="evidence"></p></details>
      </section>
      <section id="plan"><h2 id="f" tabindex="-1">下面只拟下一问</h2>
        <p>本次拟用哪一站？不改会话默认。</p>
        <div id="options"><button id="east" disabled>排期 · 书社　东馆　已停用</button>
          <button id="west">排期 · 书社　西馆　可选</button></div>
        <p id="note" role="status"></p><button id="save" disabled>留作下问，不发送</button>
      </section>
    </main><footer><button id="exit">回原句，不保存</button>　仅本机试单</footer></dialog>`;
  $('evidence').textContent=known?'试件给出了两次尝试的独立记录，第一站拒绝。不是现在的设置推出来的。':
    '只有会话在发问时的选择、末次统计和两馆当时的别称。统计没有分记尝试。不能据此判断另一馆没有接过问题。';
  const draft=$('draft');draft.setSelectionRange(2,4,'backward');$('sentence').scrollIntoView({block:'center'});
  function move(past) {
    $('report').hidden=split&&!past;$('plan').hidden=split&&past;
    const target=$(past?'r':'f');target.focus({preventScroll:true});
    $(past?'report':'plan').scrollIntoView({block:'start'});
  }
  $('open').onclick=()=>{
    ++visit;$('sheet').showModal();$('save').disabled=true;$('more').open=false;
    $('note').textContent='';move(true);
  };
  $('past').onclick=()=>move(true);$('future').onclick=()=>move(false);$('exit').onclick=()=>$('sheet').close();
  $('west').onclick=()=>{
    const expected=revision,v=visit;
    $('note').textContent=`只拟西馆 · ${now}。没有备用站。`;$('save').disabled=false;
    $('save').onclick=()=>{
      if(!$('sheet').open||v!==visit||$('plan').hidden||$('save').disabled)return;
      if(revision!==expected){$('save').disabled=true;$('note').textContent='设置已变，未保留。请重选。';return}
      choice='西馆';writes++;$('sheet').close();$('result').textContent=`下一问已拟${choice}，没有发送。`;
    };
  };
  window.rename=()=>{revision++;now='新馆';$('west').textContent='排期 · 新馆　西馆　可选'};
  window.facts=()=>{
    const frame=$('list').getBoundingClientRect();
    function full(id){const b=$(id).getBoundingClientRect();return b.width>0&&b.top>=frame.top&&b.bottom<=frame.bottom}
    return {past:$('report').textContent,full:['reason','f','west','save'].map(full),choice,writes,
      wide:[$('list'),$('sheet'),document.documentElement].some(x=>x.scrollWidth>x.clientWidth),
      position:$('sentence').getBoundingClientRect().top,focus:document.activeElement.id,
      sel:[draft.value,draft.selectionStart,draft.selectionEnd,draft.selectionDirection]};
  };
}

(async()=>{
  const b=await chromium.launch({executablePath:process.env.CHROME_BIN,headless:true});
  const out=[],faults=[];
  try{
    for(const [width,height] of [[320,568],[390,844]]){
      const p=await b.newPage({offline:true,viewport:{width,height}});
      p.on('pageerror',e=>faults.push(e.message));p.on('request',r=>faults.push(r.url()));
      const click=id=>p.locator('#'+id).click({timeout:3000}),facts=()=>p.evaluate(()=>facts());
      for(const known of [false,true])for(const split of [false,true]){
        await p.evaluate(draw,{known,split});const home=await facts();
        await click('open');const read=await facts();assert(read.full[0]&&!read.wide);
        assert.equal(read.focus,'r');assert.equal(read.past.includes('未分记'),!known);
        // Last past control -> next real tab stop, not a count of DOM elements.
        await p.locator('summary').focus();await p.keyboard.press('Tab');
        const adjacent=(await facts()).focus;assert.equal(adjacent,split?'exit':'west');
        await click('past');await p.locator('summary').click();await click('future');const edit=await facts();
        assert(edit.full[2]&&edit.full[3]&&!edit.wide);assert.equal(edit.focus,'f');
        assert(await p.locator('#east').isDisabled());await click('west');
        await p.evaluate(()=>{window.oldClick=document.getElementById('save').onclick});
        await p.keyboard.press('Escape');const back=await facts();assert.equal(back.writes,0);
        assert.equal(back.focus,'open');assert.equal(back.position,home.position);assert.deepEqual(back.sel,home.sel);
        await click('open');await click('future');await click('west');await p.evaluate(()=>oldClick());assert.equal((await facts()).writes,0);
        await p.locator('#save').scrollIntoViewIfNeeded();const box=await p.locator('#save').boundingBox();
        await p.mouse.move(box.x+box.width/2,box.y+box.height/2);await p.mouse.down();await p.evaluate(()=>rename());await p.mouse.up();
        assert.equal((await facts()).writes,0);assert(await p.locator('#save').isDisabled());
        assert.match(await p.locator('#note').innerText(),/未保留/);
        await click('past');assert.equal((await facts()).past,read.past);
        await click('future');await click('west');await click('save');const done=await facts();
        assert.equal(done.writes,1);assert.equal(done.choice,'西馆');assert.equal(done.position,home.position);
        assert.deepEqual(done.sel,home.sel);assert.equal(done.past,read.past);
        out.push({width,height,known,split,read:read.full,edit:edit.full,adjacent});
      }
      await p.close();
    }
    assert.deepEqual(faults,[]);console.log(b.version(),JSON.stringify(out));
  }finally{await b.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
