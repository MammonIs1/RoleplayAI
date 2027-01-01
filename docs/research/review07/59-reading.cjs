// Offline scripted reading study; no storage, no execution, no provider or Android code.
// Run with NODE_PATH and CHROME_BIN as in 56-stage.md.
const assert=require('node:assert/strict');
const {chromium}=require('playwright-core');

function mount({length}){
  const $=id=>document.getElementById(id);
  const lines=['侧门在南边，来宾可以从长廊进入。','不便走台阶的读者可由东口到达大厅。',
    '寄存处设在阅览室外，票根请留到散场。','请勿将饮品带入资料室。','合照在读书结束后进行。'];
  const notes=n=>Array.from({length:n},(_,i)=>`<p>${lines[i%lines.length]}</p>`).join('');
  const original='读书夜 · 开场时间待定。';
  let rev=1, visit=0, state='pending', updated=false, edits=0;
  document.documentElement.lang='zh';
  document.body.innerHTML=`<style>
    *{box-sizing:border-box} [hidden]{display:none!important}body{margin:0;background:#fcf7ed;color:#1a3838;
      display:grid;height:100dvh;grid-template-rows:auto minmax(0,1fr) auto;font:17px/1.56 sans-serif}
    header,footer{padding:6px 14px}header{border-bottom:1px solid #89aaa0}footer{border-top:1px solid #89aaa0}
    main{overflow-y:auto;overflow-anchor:none;padding:0 16px}article{max-width:36em;margin:0 auto}
    h1{font:600 20px/1.6 serif;margin:0}p{margin:10px 0}blockquote{margin:18px 0 10px 2em;font:18px/1.6 serif}
    time,small{font:15px/1.5 sans-serif;letter-spacing:.03em}button,summary{background:none;color:#005d60;
      font:600 16px/1.45 sans-serif;min-height:48px;border:none;padding:10px 6px;text-decoration:underline}
    textarea{font:inherit;line-height:1.25;padding:5px;background:#fffdf7;color:inherit;width:100%;border:1px solid #4a7974}
    dialog{width:100%;max-width:35em;max-height:100%;color:inherit;background:#fcf7ed;border:none;padding:14px}
    dialog::backdrop{background:#173537}#exception{border-inline-start:3px solid #943d28;padding-left:10px;scroll-margin-block-start:8px}
    strong,#status,#reason{color:#86341a}#claim{font:600 22px/1.4 serif}#decision{min-height:48px}
    .row{display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap}
  </style>
    <header><h1>周五读书夜</h1><small>主线　·　讨论正用第八答</small></header>
    <main id="scroll"><article>
      <p><time>周四　19:41</time>　排期</p>${notes(5)}
      <p id="source">第八答说「八点开场」。</p><button id="older">只读第七答</button>
      <blockquote>我　请复核上面的开场时间。不要发通知。</blockquote>
      <p><time>19:46</time>　排期　／　据第八答</p>
      <details id="summary"><summary>核对思路</summary>
        <p>先找本周的更正。入场与开场分开核对，去年的时间不作依据。</p>
      </details>
      <section id="result"><p>在找主办方的更正。</p></section>
    </article></main>
    <footer><div class="row"><button id="change">看变化</button><small id="status" role="status">在查通知</small><button id="end">到末尾</button></div>
      <label>本机简报　·　不发送<textarea id="draft" rows="2">${original}</textarea></label>
    </footer>
    <dialog id="old"><h1>只读第七答</h1><p>主线仍用第八答</p>${notes(8)}
      <p id="marker" tabindex="-1">第七答说「七点开场」。</p>${notes(7)}<button id="close">回讨论</button></dialog>
    <dialog id="compare"><h1>只改本机简报</h1><p>根据第八答的复核，通知未取到。</p>
      <p>现在：<span id="before"></span></p><p>改后：<span id="after"></span></p>
      <p role="status" id="reason"></p><button id="write">写入简报</button><button id="cancel">不改</button></dialog>`;
  $('draft').oninput=()=>rev++;
  $('older').onclick=()=>{$('old').showModal();$('marker').focus();$('marker').scrollIntoView({block:'center'})};
  $('close').onclick=()=>$('old').close();
  $('cancel').onclick=()=>$('compare').close();
  $('end').onclick=()=>{$('scroll').scrollTop=$('scroll').scrollHeight};
  $('change').onclick=()=>{$(updated?'exception':'result').scrollIntoView({block:'start'})};
  function review(){
    const v=rev, session=++visit, before=$('draft').value, next='读书夜 · 八点是原答说法，开场尚未核实。';
    $('before').textContent=before;$('after').textContent=next;$('reason').textContent='';
    $('write').disabled=false;$('compare').showModal();
    $('write').onclick=()=>{
      if(!$('compare').open || state!=='text' || session!==visit)return;
      if(rev!==v || before!==$('draft').value){
        $('reason').textContent='简报已另改，未写入。请回去重看。';$('write').disabled=true;return;
      }
      $('draft').value=next;rev++;edits++;$('compare').close();
    };
  }
  window.receive=outcome=>{
    if(updated)throw Error('one attempt per study');updated=true;state=outcome;
    $('status').textContent=outcome==='text'?'有答，未核实':'未取得答复';
    $('result').innerHTML=`<div id="exception"><strong>搜索失败　·　没核到通知</strong>
      <p>问的是开场。现有材料只能说明入场时间。</p></div>`+
      (state==='text'?`<p id="claim">助手仍答「晚八点」。</p><p>第八答的开场时间没有新依据。</p>
        ${notes(length)}<div id="decision"><small>据第八答　·　未核实</small><button id="review">看拟改的一句</button></div>`:
        `<p id="claim">随后也没有收到答复。</p><div id="decision">保留简报。没有再次查询。</div>`);
    if(state==='text')$('review').onclick=review;
  };
  window.revised=()=>{rev+=2}; // simulate a new edit revision, even if the text is equal
  window.facts=()=>{
    const box=$('scroll').getBoundingClientRect();
    const full=id=>{const b=$(id).getBoundingClientRect();return b.top>=box.top && b.bottom<=box.bottom};
    const input=$('draft');
    return {edits,text:input.value,selection:[input.selectionStart,input.selectionEnd,input.selectionDirection],
      top:$('scroll').scrollTop,marker:$('marker').getBoundingClientRect().top,focus:document.activeElement.id,
      expanded:$('summary').open,source:$('source').textContent,h:box.height,
      view:updated?['exception','claim','decision'].map(full):[]};
  };
}

(async()=>{
  const b=await chromium.launch({executablePath:process.env.CHROME_BIN,headless:true});
  const output=[], faults=[];
  try{
    for(const [width,height] of [[320,568],[390,844]]){
      const p=await b.newPage({offline:true,viewport:{width,height}});
      p.on('request',r=>faults.push(r.url()));p.on('pageerror',e=>faults.push(e.message));
      const click=id=>p.locator('#'+id).click({timeout:3000});const facts=()=>p.evaluate(()=>facts());
      for(const [outcome,length] of [['text',0],['text',12],['text',24],['failed',0]]){
        await p.evaluate(mount,{length});
        await p.evaluate(()=>{const e=document.querySelector('#draft');const i=e.value.indexOf('待定');e.focus();e.setSelectionRange(i,i+2,'backward')});
        await p.locator('summary').click();await click('older');const here=await facts();
        assert.equal(here.focus,'marker');assert(here.expanded && here.marker>0 && here.marker<height);
        assert.deepEqual(here.selection,[here.text.indexOf('待定'),here.text.indexOf('待定')+2,'backward']);
        await p.evaluate(v=>receive(v),outcome);
        const later=await facts();assert.deepEqual({...later,view:[]},here);
        await p.keyboard.press('Escape');const back=await facts();
        assert.equal(back.focus,'older');assert.equal(back.top,here.top);assert.equal(back.edits,0);
        assert.equal(back.source,here.source);assert.deepEqual(back.selection,here.selection);assert(back.expanded);
        const at={};for(const id of ['change','end','change']){
          await click(id);const f=await facts();if(at[id])assert.deepEqual(at[id],f.view);at[id]=f.view;
          if(process.env.READING_DIAG)console.error({width,height,outcome,length,id,full:f.view},await p.evaluate(()=>
            ['scroll','exception','claim','decision'].map(k=>{const b=document.getElementById(k).getBoundingClientRect();return [b.top,b.bottom]})));
        }
        assert(at.change[0] && at.change[1] && at.end[2]);
        output.push({width,height,net:here.h,outcome,length,...at});
        if(outcome==='failed'){assert.equal(await p.locator('#review').count(),0);continue}
        await click('end');await click('review');await p.evaluate(()=>{window.priorAction=document.getElementById('write').onclick});
        await click('cancel');assert.equal((await facts()).text,here.text);
        await click('review');await p.evaluate(()=>priorAction());assert.equal((await facts()).edits,0);
        const pos=await p.locator('#write').boundingBox();
        await p.mouse.move(pos.x+pos.width/2,pos.y+pos.height/2);await p.mouse.down();
        await p.evaluate(()=>revised());await p.mouse.up();
        assert.equal(await p.locator('#write').isDisabled(),true);assert.equal((await facts()).edits,0);
        assert.equal((await facts()).text,here.text);await click('cancel');await click('review');await click('write');
        const done=await facts();assert.equal(done.edits,1);assert.equal(done.text,'读书夜 · 八点是原答说法，开场尚未核实。');
        assert.equal(done.source,here.source);
      }
      await p.close();
    }
    assert.deepEqual(faults,[]);console.log(b.version(),JSON.stringify(output));
  }finally{await b.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
