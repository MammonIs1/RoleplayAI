// Browser half. Only literal DOM text crosses the bridge. Arrival is NOT navigation.
'use strict';
module.exports = async function margin({mode, notice = 'short'}) {
  const $ = id => document.getElementById(id);
  const root = document.documentElement;
  root.lang = 'zh-CN';
  document.title = '回信是哪一稿的 · 离线试件';
  document.body.innerHTML = `<header><span>离线试件</span><nav aria-label="外观">
      <button id="A">晴昼</button><button id="B">蓝夜</button><button id="C">画报</button></nav></header>
    <main><article class="post">
      <div id="work" hidden>
        <h1 id="folio" tabindex="-1"></h1>
        <label for="pen" id="mine"></label>
        <textarea id="pen" rows="3" spellcheck="false"></textarea>
        <p id="signal" role="status" aria-atomic="true" hidden><span id="hint"></span><i id="space" aria-hidden="true"></i></p>
        <div id="shelf" class="buttons">
          <button id="lookup" class="primary">查这次记录</button>
          <button id="save">存为下一稿</button><button id="reset">还原已存稿</button>
        </div>
        <div id="offer">
          <label><input type="checkbox" id="copy">另留递交时的文字，供我回查</label>
          <button id="review" class="primary">看要交的字</button>
        </div>
        <p class="caption" id="why" role="status"></p>
      </div>
      <section id="letter" hidden aria-labelledby="whose">
        <h2 id="whose" tabindex="-1"></h2>
        <div id="evidence">
          <div id="comparison"><div id="present"><span class="tag" id="which"></span><p id="now"></p></div>
            <div id="then"><span class="tag" id="held"></span><p id="old"></p></div></div>
          <div id="voice"><span class="tag" id="by"></span><p id="task"></p><p id="answer"></p></div>
        </div>
        <p id="boundary" class="caption"></p>
        <div class="buttons" id="options"><button id="back">回到落笔处</button>
          <button id="switch"></button><button id="again">再查本机记录</button>
          <button id="preview" class="primary">预览段末加一句</button></div>
      </section>
      <section id="proof" hidden>
        <h1 id="headline" tabindex="-1"></h1><p id="scope"></p>
        <p id="sample" class="line"></p><p class="caption" id="detail"></p>
        <div class="buttons"><button id="decline">不做，回去</button>
          <button id="give" class="primary">只请它核这段</button>
          <button id="choose" class="primary">按上面另存下一稿</button></div>
      </section>
      <p id="failure" role="alert"></p>
      <button id="reopen" hidden>重开已存稿</button>
    </article></main>`;
  const main = document.querySelector('main'), pen = $('pen');
  function theme(m) {
    root.dataset.mode = m;
    for (const k of 'ABC') $(k).setAttribute('aria-pressed', k === m);
  }
  for (const k of 'ABC') $(k).onclick = () => theme(k);
  theme(mode);
  let state, dirty, bookmark, entry, token, busy = false;
  async function act(op, args, success) {
    if (busy) return;
    busy = true;
    main.setAttribute('aria-busy','true');
    const last = pen.readOnly;
    pen.readOnly = true;
    try {
      const value = await window.post(op,args);
      pen.readOnly = last;
      if (value.issue) {
        if (op === 'save') $('why').textContent = value.issue;
        else {
          for (const k of ['work','letter','proof']) $(k).hidden = true;
          $('failure').textContent = value.issue;
          $('reopen').hidden = false;
          $('reopen').focus();
        }
      } else success(value);
    } finally {
      busy = false;
      main.setAttribute('aria-busy','false');
    }
  }
  function idle() {
    $('work').hidden = false;
    $('work').classList.remove('reading');
    $('mine').textContent = state.chosen ? '我的一段 · 另行是助手意见' : '我的一段 · 每次改一个汉字';
    pen.readOnly = state.chosen;
    $('proof').hidden = $('letter').hidden = true;
    $('why').textContent = dirty ? '有未存的字。先存或还原，回信不能改它。' :
      state.blocked ? '核对记录不可查。自己的稿还在，没有重问。' : '场馆原件已移走。';
    $('review').disabled = dirty;
    $('save').disabled = $('reset').disabled = !dirty;
  }
  function signal(arrived) {
    const m = state.note;
    if (!m) return;
    m.arrived = arrived;
    const line = `回信到了 · 第 ${m.rev} 稿，只问时间，没问门向`;
    $('space').textContent = notice === 'reserved' ? line : '';
    const short = `第 ${m.rev} 稿 · 时间／${arrived ? '已有回信' : '未见回信'}`;
    $('hint').textContent = m.used ? `已把第 ${m.rev} 稿的回信另加一行` :
      notice === 'short' ? short : arrived ? line : `未见回信 · 第 ${m.rev} 稿`;
  }
  // Local delivery happens independently of the UI. No new button, page swap,
  // selection assignment, automatic scroll, or conversion of a pending tap.
  window.arrived = () => {
    signal(true);
    if (!$('letter').hidden && !entry.reply) $('by').textContent = entry.recipient + '　／　记录有变';
  };
  function render(v) {
    state = v;
    const {draft:d,note:m} = v;
    dirty = false;
    idle();
    $('reopen').hidden = true;
    $('failure').textContent = '';
    $('folio').textContent = `北厅　／　第 ${d.rev} 稿`;
    pen.value = d.text;
    pen.setSelectionRange(d.cursor,d.cursor);
    $('lookup').hidden = $('signal').hidden = !m;
    $('signal').classList.toggle('flow',notice !== 'reserved');
    $('offer').hidden = !!m || state.blocked;
    $('save').hidden = $('reset').hidden = state.chosen;
    signal(m?.arrived);
    main.scrollTop = 0;
    $('folio').focus({preventScroll:true});
  }
  pen.oninput = () => { dirty = true; idle(); };
  pen.onselect = remember;
  function remember() {
    if (!$('letter').hidden || !$('proof').hidden) return;
    bookmark = [pen.selectionStart,pen.selectionEnd,pen.selectionDirection,pen.scrollTop,main.scrollTop];
  }
  function back() {
    idle();
    const [a,b,dir,y,top] = bookmark;
    pen.focus({preventScroll:true});
    pen.setSelectionRange(a,b,dir);
    pen.scrollTop = y;
    main.scrollTop = top;
  }
  function read(full) {
    const decide = full === 'fit';
    if (decide) full = false;
    const {note:m,draft:d} = state, e = entry;
    $('work').classList.add('reading');
    pen.readOnly = true;
    $('mine').textContent = dirty ? '手上未存' : '现在的稿';
    $('work').hidden = full;
    $('letter').hidden = false;
    $('proof').hidden = true;
    $('letter').dataset.layout = full ? 'whole' : 'near';
    $('whose').textContent = `问的是第 ${e.rev} 稿　／　已存第 ${d.rev} 稿`;
    $('present').hidden = !full;
    $('which').textContent = dirty ? '手上未存' : '现在的稿';
    $('now').textContent = full ? pen.value : '';
    $('held').textContent = e.past ? `递交时 · 第 ${e.rev} 稿` : '递交时的字不可查';
    $('old').textContent = e.past || '';
    $('by').textContent = e.recipient + '　／　仅问时间';
    $('task').textContent = e.purpose;
    $('answer').textContent = e.reply || '上次查时，没有可读回信。不确定助手是否收到。';
    $('boundary').textContent = e.used ? '那句意见已另行加入。' : dirty ? '还有字没存，回信没看过手上这一份。' :
      d.rev !== m.rev ? `不是给第 ${d.rev} 稿的。字相同也不沿用。` :
      !e.reply ? '这里只查本机，不再问。' : '不核门向。看过不会改稿。';
    $('switch').textContent = full ? '在原处对照' : '整页对照';
    $('again').hidden = !!e.reply;
    $('preview').hidden = !e.canAppend || dirty;
    // Pick only when opening. Never auto-replace the page under a reader.
    if (decide && (pen.scrollHeight > pen.clientHeight ||
        $('boundary').getBoundingClientRect().bottom - $('mine').getBoundingClientRect().top > main.clientHeight)) {
      return read(true);
    }
    $('whose').focus({preventScroll:true});
    if (full) main.scrollTop = 0;
    else {
      const top = $('mine').getBoundingClientRect().top, bottom = $('boundary').getBoundingClientRect().bottom;
      const view = main.getBoundingClientRect();
      const start = bottom - top <= view.height ? top : $('whose').getBoundingClientRect().top;
      main.scrollTop += Math.floor(start - view.top);
    }
  }
  function proof(v) {
    token = v.id;
    const sending = !!v.recipient;
    $('work').hidden = $('letter').hidden = true;
    $('proof').hidden = false;
    $('headline').textContent = sending ? `只核第 ${v.rev} 稿` : `预览第 ${v.rev} 稿`;
    $('scope').textContent = sending ? `${v.recipient} · 本机示例　${v.purpose}` : '另起一行，加在我的段末。';
    $('sample').textContent = v.text;
    $('detail').textContent = sending ? (v.keep ? '另留这次递交的文字供我回查。' : '不另留这次递交的文字。') : '没有再问，也不再交出这一稿。';
    $('give').hidden = !sending;
    $('choose').hidden = sending;
    main.scrollTop = 0;
    $('headline').focus({preventScroll:true});
  }
  $('save').onclick = () => act('save',{rev:state.draft.rev, text:pen.value},render);
  $('reset').onclick = () => render(state);
  $('review').onclick = () => {
    remember();
    return act('address',{rev:state.draft.rev,keep:$('copy').checked},proof);
  };
  $('give').onclick = () => act('give',{id:token},render);
  $('lookup').onclick = () => {
    remember();
    return act('read',{rev:state.draft.rev},v => { entry = v; read('fit'); });
  };
  const whole = () => $('letter').dataset.layout === 'whole';
  $('switch').onclick = () => read(!whole());
  $('again').onclick = () => act('read',{rev:state.draft.rev},v => { entry = v; read(whole()); });
  $('preview').onclick = () => act('append',{rev:state.draft.rev},proof);
  $('choose').onclick = () => act('choose',{id:token},render);
  $('decline').onclick = () => act('state',{},v => {
    if (v.draft.rev === state.draft.rev) back(); else render(v);
  });
  $('back').onclick = back;
  $('reopen').onclick = () => act('state',{},render);
  await act('state',{},render);
};
