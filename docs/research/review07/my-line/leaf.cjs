// Browser half. All outside strings are literal text, never source HTML.
'use strict';
module.exports = async function mount(mode) {
  const $ = id => document.getElementById(id);
  const esc = text => String(text).replaceAll('&', '&amp;').replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;').replaceAll('"', '&quot;');
  const btn = (id, label, primary = false) =>
    `<button id="${id}" class="${primary ? 'primary' : ''}">${label}</button>`;
  const actions = (...items) => `<div class="buttons">${items.join('')}</div>`;
  const row = (title, body, id, rest = '') => `<section class="row">
    <span class="tag">${title}</span><p class="line" id="${id}">${body}</p>${rest}</section>`;
  const tag = label => `<span class="tag">${label}</span>`;
  const word = (text, changes) => [...text].map((ch, i) =>
    changes.includes(i) ? `<mark>${esc(ch)}</mark>` : esc(ch)).join('');
  const title = (label, text) => `${tag(label)}<h1 tabindex="-1">${text}</h1>`;
  const hero = (label, text) => `<div class="hero"><div>${title(label, text)}</div>
    <svg viewBox="0 0 160 124" aria-hidden="true">
      <path class="balcony" d="M0 124V53L78 5l82 48v71Z"/>
      <path class="negative" d="M30 124V71a50 50 0 0 1 100 0v53Z"/>
      <circle class="sun" cx="90" cy="60" r="36"/>
      <path class="aperture" d="m100 22 10 78H58Z"/>
      <path class="balcony" d="M30 92h100v32H30zM0 41l76-39-62 39z"/>
      <path class="negative" d="M48 124h65v-6H48zm8-10h49v-6H56zm8-10h33v-6H64z"/>
      <path class="aperture" d="M11 61h6v21h-6zm132 0h6v21h-6z"/>
    </svg></div>`;
  document.documentElement.lang = 'zh-CN';
  document.title = '我的一段 · 离线试件';
  document.body.innerHTML = `<header><span>离线试件</span><nav aria-label="外观">
      ${btn('A', '晴昼')}${btn('B', '蓝夜')}${btn('C', '画报')}</nav></header>
    <main><article></article></main>
    <dialog id="meter" aria-labelledby="mt"><h1 id="mt">只摘一个「9」？</h1>
      <p>两次联排，平均每小时少用电了吗？</p>
      <table><thead><tr><th>场次</th><th>度</th><th>分钟</th><th>度／时</th></tr></thead>
        <tbody><tr><th>上次</th><td>12</td><td>120</td><td>6</td></tr>
        <tr><th>本次</th><td>9</td><td id="minutes"></td><td id="hour"></td></tr></tbody></table>
      <p id="rate" role="status"></p>${tag('只换本次时长 · 不写进稿')}
      <div class="switches">${btn('m0', '未知')}${btn('m60', '60 分钟')}${btn('m120', '120 分钟')}</div>
      ${actions(btn('back', '回原处', true))}</dialog>`;
  const main = document.querySelector('main'), leaf = document.querySelector('article');
  function fit() {
    leaf.classList.remove('running');
    if (leaf.dataset.layout !== 'adaptive' || !$('put')) return;
    const bottom = $('put').closest('.buttons').getBoundingClientRect().bottom + main.scrollTop;
    if (bottom > main.getBoundingClientRect().bottom) leaf.classList.add('running');
  }
  window.addEventListener('resize', fit);
  function theme(key) {
    const here = leaf.querySelector('[data-anchor]');
    const old = here?.getBoundingClientRect();
    const visible = old && old.top < main.getBoundingClientRect().bottom && old.bottom > main.getBoundingClientRect().top;
    document.documentElement.dataset.mode = key;
    for (const k of 'ABC') $(k).setAttribute('aria-pressed', k === key);
    fit();
    if (visible) here.scrollIntoView({block: 'nearest'});
  }
  for (const k of 'ABC') $(k).onclick = () => theme(k);
  theme(mode);
  function meter(min) {
    const rate = min ? 9 * 60 / min : null;
    $('minutes').textContent = min || '未知';
    $('hour').textContent = rate ?? '未知';
    $('rate').textContent = rate === null ? '总量少了。每小时还不知道。' :
      `每小时${rate > 6 ? '多' : '少'}了 ${Math.abs(rate - 6) / 6 * 100}%。`;
    for (const m of [0, 60, 120]) $('m' + m).setAttribute('aria-pressed', min === m);
  }
  for (const m of [0, 60, 120]) $('m' + m).onclick = () => meter(m);
  $('back').onclick = () => $('meter').close();

  let busy = false;
  async function go(op, args) {
    if (busy) return;
    busy = true;
    main.setAttribute('aria-busy', 'true');
    try {
      const item = await window.atDesk(op, args);
      if (item.problem) { $('explain').textContent = item.problem; return; }
      render(item);
    } finally {
      busy = false;
      main.setAttribute('aria-busy', 'false');
    }
  }
  function render(item) {
    const {page, w} = item;
    const on = (id, action) => { $(id).onclick = action; };
    const home = () => go('home');
    function show(body, anchor) {
      leaf.innerHTML = body;
      leaf.dataset.page = page;
      leaf.dataset.layout = page === 'proof' ? item.layout || 'adaptive' : '';
      main.scrollTop = 0;
      fit();
      leaf.querySelector('h1').focus({preventScroll: true});
      if (anchor) $(anchor).dataset.anchor = '';
    }
    switch (page) {
      case 'start':
        show(hero('北厅　／　场馆通知', '今晚的演出') +
          row('我', esc(item.question), 'question') +
          `<p>仅用这份合成通知。本机预写回答，不联网。</p>` +
          actions(btn('ask', '只问这句', true)) + btn('counter', '另看：电表里的一格'), 'question');
        on('ask', () => go('ask', {question: $('question').textContent}));
        on('counter', () => { meter(0); $('meter').showModal(); });
        break;
      case 'answer':
        show(hero('我问', esc(item.question)) + tag('本机示例答复') +
          `<dl class="bill" id="bill"><dt>入场</dt><dd>八点</dd><dt>开演</dt><dd>未写</dd></dl>
          <p>八点指入场。仅凭通知，不能说八点开演。</p>` +
          actions(btn('origin', '核通知原句', true), btn('leave', '读完了')), 'bill');
        on('origin', () => go('origin'));
        on('leave', () => render({page: 'away'}));
        break;
      case 'origin': {
        const labels = ['上期留样', '本期通知', '附注'];
        show(title('北厅　／　通知原件', '两处都写着八点') +
          item.passages.map((p, i) => row(labels[i], esc(p), 'line' + i, item.allowed[i] ?
            `<p class="caption">可独立留一份</p><div class="switches">${btn('entry', '只取入场一句')}${btn('both', '两句都取')}</div>` :
            `<p class="caption">只读</p>`)).join('') + btn('cancel', '回到问答'), 'line1');
        for (const key of ['entry', 'both']) if ($(key)) on(key, () => go('pick', {i: 1, scope: key}));
        on('cancel', home);
        break;
      }
      case 'pick':
        show(title('本期通知　／　只取划线处', '这次留哪些字？') +
          row('原段', `<mark>${esc(item.text)}</mark>${esc(item.paragraph.slice(item.text.length))}`, 'passage') +
          `<div class="slip">${row('会留下', esc(item.text), 'sample')}</div>
           <p>另留本机稿和回查位置，不改问答。纯文字另选写出。</p>` +
          actions(btn('keep', `只留这 ${item.text.length} 字`, true), btn('cancel', '重新取'), btn('drop', '不留')), 'sample');
        on('keep', () => go('keep', {id: item.id}));
        on('cancel', () => go('origin'));
        on('drop', home);
        break;
      case 'desk':
        show(title(`本机　／　第 ${w.rev} 稿`, '我的一段') +
          row(w.rev > 1 ? '我改过' : '摘录', word(w.text, w.changed), 'current') +
          `<p class="caption">${w.rev > 1 ? '划线字由我动过，不是引文。' : '与问答分开保存。'}</p>
            <p id="availability">${item.attached ? '可对照当时取的字。' : '原件不可查，独立稿仍可改。'}</p>` +
          actions(btn('edit', '改一个字', true), btn('proof', '核对写出内容'), btn('leave', '先合上')) +
          (item.attached ? `<div class="slip">${tag('试验条件 · 不改本机稿')}${btn('detach', '移走合成通知')}</div>` : ''), 'current');
        on('edit', () => render({page: 'edit', w}));
        on('proof', () => go('proof', {rev: w.rev}));
        on('leave', () => render({page: 'away'}));
        if (item.attached) on('detach', () => go('detach'));
        break;
      case 'edit': {
        show(title(`本机　／　第 ${w.rev} 稿`, '只改自己的字') +
          row('已存', esc(w.text), 'before') +
          `<label for="editor">换一个汉字，标点不变</label><textarea rows="3" id="editor" spellcheck="false"></textarea>
            <p id="explain" class="caption" role="status">还没写入。合页前请先存稿。</p>` +
          actions(btn('save', '存为下一稿', true), btn('cancel', '不改')), 'editor');
        const box = $('editor');
        box.value = w.text;
        box.focus();
        box.setSelectionRange(w.cursor, w.cursor);
        on('save', () => go('save', {rev: w.rev, text: box.value}));
        on('cancel', home);
        break;
      }
      case 'proof': {
        const mine = w.rev === 1 ? '摘录' : '我改过';
        const stamp = `第 ${w.rev} 稿　／　${mine}`;
        const layout = item.layout || 'adaptive';
        const repeat = layout === 'repeat';
        const [label, target] = {adaptive:['改写另排一遍','repeat'], repeat:['让改写直接出样','unified'],
          unified:['题头随空间','adaptive']}[layout];
        const preview = !item.id ? row(stamp, word(w.text, w.changed), 'payload') :
          (repeat ? row(mine, word(w.text, w.changed), 'rewrite') : '') +
          `<div class="slip">${tag(`${stamp}　·　只写下面的字`)}<output id="payload">${
            repeat ? esc(w.text) : word(w.text, w.changed)}</output></div>`;
        show(title('临时试写　／　纯文字', item.id ? '只写这一段' : '核对这一稿') +
          (item.original ? row('原句', word(item.original, w.changed), 'original') :
            `<p class="caption" id="lost">原件不可查，不代填原话。</p>`) + preview +
          (item.id ? actions(btn('put', '写入临时文件', true), btn('cancel', '不写')) :
            `<p>只有本机留用权，不可写出。</p>${btn('cancel', '回到稿子')}`) +
          (item.original && item.id ? btn('layout', '试排：' + label) : ''), 'payload');
        if ($('layout')) on('layout', () => render({...item, layout: target}));
        if (item.id) on('put', () => go('put', {id: item.id}));
        on('cancel', home);
        break;
      }
      case 'written':
        show(title(`本机　／　第 ${item.rev} 稿`, '写过了，还没核对') +
          actions(btn('read', '再打开读一遍', true)));
        on('read', () => go('read', {rev: item.rev}));
        break;
      case 'read':
        show(title(`读回　／　${item.bytes} 字节`, item.same ? '与稿子逐字节相同' : '和稿子不同') +
          (item.same ? row('文件', esc(item.text), 'actual') : '<p>没有重试，稿子仍在。</p>') +
          `<p>只在本机核对，未发送给别人。</p>` + btn('resume', '回到稿子'));
        on('resume', home);
        break;
      case 'away':
        show(title('离线试件', '已合上') + btn('resume', '回原处', true));
        on('resume', home);
        break;
      case 'stop':
        show(title('离线试件', '在这里停下') + `<p>${esc(item.reason)}</p>` + btn('resume', '回去看'));
        on('resume', home);
        break;
    }
  }
  await go('home');
};
