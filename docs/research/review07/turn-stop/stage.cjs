'use strict';
// Replay the verified JVM transcripts, not a second invented success path.
const {chromium}=require('playwright-core');
const rows=JSON.parse(require('node:fs').readFileSync(0,'utf8'));

function study({rows,look,size}) {
  const A='请写林岚走进旧书店后的开场。', B='换成第一人称，先写推门的声音。';
  document.documentElement.lang='zh-CN';
  document.documentElement.style.fontSize=size+'px';
  document.body.dataset.look=look;
  const tags={day:['原问','对象：原问'],night:['正在读','这一问'],press:['原问','本次旁注']}[look];
  const ok=(v,msg)=>{if(!v) throw new Error(`${look}/${size}: ${msg}`);};
  function compose() {
    window.scrollTo(0,0);
    document.body.innerHTML=`<main><article><div><header>${tags[0]}</header><p>${A}</p></div>
      <aside><button>停止这一问</button><b>${tags[1]}</b><span role="status"></span></aside></article>
      <section><label for="draft">下一句 · 草稿</label><textarea rows="3" id="draft"></textarea>
      <footer><button hidden>发送下一句</button></footer><output></output></section></main>`;
    const $=s=>document.querySelector(s), stop=$('aside button'), note=$('span'), text=$('textarea'),
          send=$('footer button'), result=$('output');
    const state={asked:false,sealed:false,joined:false,isolated:false,success:false,sent:[],answers:0};
    let revision=0, pending=null, composing=false, pointer=null, key=null, gate=null;
    const tickets=new WeakMap();
    text.oninput=()=>{revision++;pointer=null;key=null;};
    text.addEventListener('compositionstart',()=>{composing=true;pointer=null;key=null;});
    text.addEventListener('compositionend',()=>{composing=false;});
    function display() {
      const open=state.joined && state.isolated && (!state.asked||state.sealed);
      if(open!==state.ready) gate=open ? Symbol('new action') : null;
      state.ready=open;
      stop.disabled=state.asked||state.ready;
      stop.textContent=state.asked?'已请求停止':state.ready?'这一问':'停止这一问';
      let status=state.sealed ? '本机不再重试。对方处理结果未知。'+(state.ready?'本机收尾完成。':'正在收尾。')
        :state.asked?'正在收尾。下一句已保留。':state.ready?(state.success?'本轮已有回答。':'本轮未获回答。'):'尚无答复。';
      if(!state.sent.length) status+=state.ready?'可另发下一句。':'可编辑，暂不能发送。';
      if(note.textContent!==status) note.textContent=status;
      send.hidden=!state.ready||!!state.sent.length;
    }
    function commit() {
      if(!state.ready||state.sent.length||composing||!text.value.trim()) return;
      pending=revision;
      state.sent.push(text.value); display();
    }
    stop.onclick=()=>{state.asked=true; display();};
    // Only a gesture that began here when armed can release here. Editor Enter is never send.
    const primary=e=>e.isPrimary && e.button===0;
    send.onpointerdown=e=>{pointer=state.ready && !composing && primary(e) ? e.pointerId : null;};
    send.onpointercancel=send.onpointerleave=()=>{pointer=null;};
    send.onpointerup=e=>{const own=primary(e)&&e.pointerId===pointer;pointer=null;if(own)commit();};
    const cleanKey=e=>document.activeElement===send && !e.repeat && !e.isComposing &&
      !e.altKey && !e.ctrlKey && !e.metaKey && !e.shiftKey;
    send.onkeydown=e=>{
      if(e.key==='Enter'||e.key===' '){e.preventDefault();if(cleanKey(e)&&state.ready&&!composing) key=e.key;}
    };
    send.onblur=()=>{key=null;pointer=null;if(gate)gate=Symbol('refocus');};
    send.onkeyup=e=>{const own=cleanKey(e)&&e.key===key;key=null;if(own)commit();};
    // Extra fixture premise: the issuer can label original intent BEFORE delivery.
    // No generic click is proof, including one delivered after navigation to the new button.
    function issue(target) {
      const e=new MouseEvent('click');
      tickets.set(e,{target,gate,revision,explicit:document.activeElement===target&&!composing});
      return e;
    }
    send.onclick=e=>{
      const t=tickets.get(e); tickets.delete(e);
      if(t?.explicit && t.target===send && gate && t.gate===gate &&
          t.revision===revision && document.activeElement===send)commit();
    };
    function ack(version) {if(version===revision) text.value='';}
    function observe(event) {
      if(event==='T')stop.click();
      if(event==='F')state.sealed=true;
      if(event==='I')state.isolated=true;
      if(event==='J')state.joined=true;
      if(/^answer\d+$/.test(event))state.success=true;
      if(event==='storedB') {
        ok(state.sent.length===1,'unrequested receipt'); ack(pending);
        result.textContent=state.sent[0]+' · 本机已接收，等待回复';
      }
      if(event==='answerB') {state.answers++;result.textContent=state.sent[0]+' · 新答';}
      display();
    }
    function edit(s) { text.value=s; text.dispatchEvent(new Event('input')); }
    edit(B);const old=revision;edit(B+'。');edit(B);ack(old); // equal text, different draft
    ok(text.value===B,'late receipt cleared same-text edit');
    display();stop.focus({preventScroll:true});const oldStop=issue(stop);
    text.focus({preventScroll:true}); text.setSelectionRange(2,5);
    return {state,stop,note,text,send,result,observe,edit,issue,oldStop};
  }
  const pointer=(b,action,button=0,isPrimary=true)=>b.dispatchEvent(
    new PointerEvent('pointer'+action,{pointerId:7,button,isPrimary}));
  const key=(b,action,repeat=false)=>b.dispatchEvent(new KeyboardEvent('key'+action,{key:'Enter',repeat,cancelable:true}));
  function audit(g,id) {
    const r=g.getBoundingClientRect();
    ok(r.width>=48 && r.height>=48 && r.left>=0 && r.right<=innerWidth,id+' target');
    return r;
  }
  const cases=[];
  let replays=0,visiblePair=0,afterScroll=0,points=0;
  for(const [id,...events] of rows) {
    const {state,stop,note,text,send,result,observe,edit,issue,oldStop}=compose();
    const origin=audit(stop,id), stopped=events.includes('T');
    const pressed=stop; pointer(pressed,'down'); key(text,'down');
    if(replays%2) text.dispatchEvent(new CompositionEvent('compositionstart'));
    for(const e of events) {
      if(e==='explicitB') {
        const target=audit(send,id);
        ok(!send.hidden && target.top>=text.getBoundingClientRect().bottom,id+' wrong action location');
        ok(target.top>=origin.bottom || target.left>=origin.right || target.right<=origin.left,id+' reused stop');
        if(target.bottom<=innerHeight && note.getBoundingClientRect().top>=0)visiblePair++;
        if(replays%2) text.dispatchEvent(new CompositionEvent('compositionend'));
        // No composition guard in the stale release and repeat cases.
        pointer(pressed,'up');pointer(send,'up');pressed.click();pressed.click();
        ok(!send.contains(document.elementFromPoint(origin.x+origin.width/2,origin.y+origin.height/2)),id+' same pixel');
        key(text,'up'); key(send,'down',true);key(send,'up');
        send.click();
        ok(!state.sent.length && text.value===B && document.activeElement===text,id+' stale activation');
        send.scrollIntoView({block:'nearest'});
        const box=send.getBoundingClientRect();
        ok(box.top>=0 && box.bottom<=innerHeight+1 && send===document.elementFromPoint(box.x+box.width/2,box.y+box.height/2),id+' unreachable');
        if(note.getBoundingClientRect().top>=0 && note.getBoundingClientRect().bottom<=innerHeight) afterScroll++;
        send.focus({preventScroll:true});
        ok(document.activeElement===send,id+' missing focus');
        send.click();ok(!state.sent.length,id+' ambiguous click');
        send.dispatchEvent(oldStop);ok(!state.sent.length,id+' queued action for A');
        const oldFocus=issue(send);text.focus({preventScroll:true});send.focus({preventScroll:true});
        send.dispatchEvent(oldFocus);ok(!state.sent.length,id+' stale focus');
        key(send,'up');ok(!state.sent.length,id+' key release alone');
        key(send,'down',true);key(send,'up');ok(!state.sent.length,id+' repeat');
        pointer(send,'up');ok(!state.sent.length,id+' pointer release alone');
        pointer(send,'down',2);pointer(send,'up',2);
        ok(!state.sent.length,id+' secondary button');
        pointer(send,'down',0,false);pointer(send,'up',0,false);
        ok(!state.sent.length,id+' nonprimary contact');
        pointer(send,'down');pointer(send,'cancel');pointer(send,'up');
        ok(!state.sent.length,id+' canceled action');
        text.dispatchEvent(new CompositionEvent('compositionstart'));
        const ime=issue(send);
        pointer(send,'down');pointer(send,'up');
        ok(!state.sent.length,id+' sent during composition');
        text.dispatchEvent(new CompositionEvent('compositionend'));send.dispatchEvent(ime);
        const superseded=issue(send);
        pointer(send,'down');edit(A);edit(B);pointer(send,'up');
        send.dispatchEvent(superseded);
        ok(!state.sent.length,id+' old action received edited draft');
        const fresh=issue(send);
        if(replays%3===0){pointer(send,'down');pointer(send,'up');}
        if(replays%3===1){key(send,'down');key(send,'up');}
        if(replays%3===2)send.dispatchEvent(fresh);
        ok(state.sent.length===1 && state.sent[0]===B && text.value===B,id+' missing or early clear');
        send.dispatchEvent(fresh);send.click();pressed.click();
        ok(state.sent.length===1,id+' duplicate');
        if(replays%2===0){edit(A);edit(B);} // a newer, identical draft before receipt
      }
      observe(e); points++;
      if(!state.sent.length) {
        ok(text.value===B && text.selectionStart===2 && text.selectionEnd===5,id+' lost edit');
        ok(send.hidden===(e!=='J'),id+' early gate');
        if(e!=='J'){send.click();ok(!state.sent.length,id+' replayed send');}
      }
      if(e==='T')ok(note.textContent.includes('正在收尾')&&!note.textContent.includes('不再重试'),id+' premature promise');
      if(e==='storedB')ok(result.textContent===B+' · 本机已接收，等待回复',id+' receipt is not a reply');
      if(stopped&&events.indexOf(e)>=events.indexOf('F'))
        ok(note.textContent.includes('本机不再重试')&&note.textContent.includes('对方处理结果未知'),id+' overclaim');
      if(!stopped&&e==='J')ok(note.textContent.includes(/^(zero|fail)\//.test(id)?'未获回答':'已有回答'),id+' control');
      if(['T','F','K','I','J','storedB'].includes(e))
        ok(document.documentElement.scrollWidth<=innerWidth && note.getBoundingClientRect().height>0,id+' clipped');
    }
    ok(state.answers===1 && result.textContent===B+' · 新答' && text.value===(replays%2===0?B:''),id+' wrong ending');
    replays++;cases.push(id);
  }
  // Independent notification permutations; not additional Java observations.
  for(const order of ['TFJIK','TFKJI','TIFJK','TJIFK']) {
    const {send,observe}=compose();let seen='';
    for(const e of order) {
      seen+=e;observe(e);
      ok(send.hidden===!['F','I','J'].every(x=>seen.includes(x)),order+' out-of-order');
    }
  }
  return {replays,points,visiblePair,afterScroll,cases};
}

(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN,
    args:['--disable-gpu','--disable-background-networking']});
  const summary={replays:0,points:0,requests:0,pairs:{},cases:{}};
  try {
    const page=await browser.newPage({offline:true,reducedMotion:'reduce',serviceWorkers:'block'});
    await page.route('**/*',route=>{summary.requests++;return route.abort();});
    await page.addStyleTag({path:require('node:path').join(__dirname,'stage.css')});
    for(const [width,height,size] of [[390,844,18],[320,568,24],[640,360,20]]) {
      await page.setViewportSize({width,height});
      for(const look of ['day','night','press']) {
        const result=await page.evaluate(study,{rows,look,size});
        summary.replays+=result.replays;summary.points+=result.points;
        summary.pairs[`${look}-${width}`]=[result.visiblePair,result.afterScroll];
        summary.cases[`${look}-${width}`]=result.cases;
      }
    }
    console.log(JSON.stringify(summary));
  } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
