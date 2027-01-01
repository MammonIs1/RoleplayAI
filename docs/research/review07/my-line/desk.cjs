// Single writer in a private temporary directory. No Android API, network or real files.
'use strict';
const fs = require('node:fs');
const path = require('node:path');
const {tmpdir} = require('node:os');
const {randomUUID} = require('node:crypto');
const {isDeepStrictEqual: equal} = require('node:util');

// An issuer supplies one sealed notice, its literal sentence boundary and a separate
// permission for derivatives. The two passages deliberately have identical text.
function seed() {
  const dir = fs.mkdtempSync(path.join(tmpdir(), 'night-'));
  fs.mkdirSync(path.join(dir, 'desk'));
  const line = '北厅今晚八点入场。请从西门验票。';
  fs.writeFileSync(path.join(dir, 'desk/notice'), JSON.stringify({
    edition: 7, decision: 1, sealed: true, readable: true, keep: 1,
    passages: [line, line, '值班名单另发。'], cut: 9,
    question: '北厅今晚八点开演吗？',
  }), {flag: 'wx'});
  return dir;
}

function desk(directory, rights = {independent: true, output: true}) {
  const file = name => path.join(directory, name);
  const read = name => fs.existsSync(file(name)) ? JSON.parse(fs.readFileSync(file(name), 'utf8')) : null;
  const write = (name, data) => {
    const staging = file(randomUUID());
    fs.writeFileSync(staging, JSON.stringify(data), {flag: 'wx'});
    fs.renameSync(staging, file(name));
  };
  let seen, proof, notified, turns = 0;
  const next = () => { seen = proof = undefined; };
  const receipt = () => {
    const source = read('notice');
    return source?.readable && source.sealed && equal(source, notified) ? source : null;
  };
  const ranges = (s, i, scope) => {
    if (!s || i !== 1 || s.keep !== i || !rights.independent) return null;
    const end = scope === 'entry' ? s.cut : scope === 'both' ? s.passages[i].length : 0;
    return end > 0 ? {edition: s.edition, decision: s.decision, i, end} : null;
  };
  const excerpt = (s, r) => s.passages[r.i].slice(0, r.end);
  function inspect(w) {
    const s = read('notice'), r = w.ref;
    if (s?.sealed && s.readable && s.edition === r.edition && s.decision === r.decision)
      return excerpt(s, r);
    return null;
  }
  const failed = reason => ({page: 'stop', reason});
  const review = '通知或许可变了。没有留稿，请回去重新核对。';
  const stale = '已有另一稿。没有覆盖，请重开核对。';
  function state() {
    next();
    const w = read('draft');
    if (w && !rights.independent) return failed('不能确认独立保留权，暂不展示。');
    if (w) return {page: 'desk', w, attached: !!inspect(w)};
    const s = read('notice');
    if (!s?.readable) return failed('通知已不可读。');
    if (!turns) return {page: 'start', question: s.question};
    if (!receipt()) return failed('通知已变，未重问。');
    return {page: 'answer', question: s.question};
  }
  function act(op, arg = {}) {
    const w = read('draft');
    if (op === 'home') return state();
    if (op === 'ask') {
      const s = read('notice');
      if (!turns && !w && s?.sealed && s.readable && arg.question === s.question) {
        notified = s;
        turns++; // Deterministic local reply to this one fixture only. No title call.
      }
      return state();
    }
    if (!w) {
      const s = receipt();
      if (op === 'origin' && s) {
        next();
        return {page: 'origin', passages: s.passages,
          allowed: s.passages.map((_, i) => !!ranges(s, i, 'both'))};
      }
      if (op === 'pick') {
        next();
        const ref = ranges(s, arg.i, arg.scope);
        if (!ref) return failed(review);
        seen = {ref, text: excerpt(s, ref), scope: arg.scope, id: randomUUID()};
        return {page: 'pick', paragraph: s.passages[ref.i], ...seen};
      }
      if (op === 'keep') {
        const a = seen;
        next();
        if (!a || a.id !== arg.id || !equal(a.ref, ranges(s, a.ref.i, a.scope)) ||
            a.text !== excerpt(s, a.ref)) return failed(review);
        write('draft', {ref: a.ref, rev: 1, text: a.text, cursor: a.text.length, changed: []});
        return state();
      }
      return failed(review);
    }
    if (!rights.independent) return state();
    if (op === 'detach') {
      next();
      notified = undefined;
      if (fs.existsSync(file('notice'))) fs.renameSync(file('notice'), file('../removed'));
      return state();
    }
    if (op === 'save') {
      next();
      if (arg.rev !== w.rev) return failed(stale);
      // The trial offers a real text field, but commits exactly one CJK replacement.
      const t = arg.text;
      const edits = typeof t === 'string' && t.length === w.text.length ?
        [...w.text].map((c, i) => c === t[i] ? -1 : i).filter(i => i >= 0) : [];
      const k = edits[0];
      if (edits.length !== 1 || !/^[\u4e00-\u9fff]$/.test(w.text[k]) || !/^[\u4e00-\u9fff]$/.test(t[k]))
        return {problem: '试件一次只换一个汉字，标点和字数不变。'};
      write('draft', {...w, cursor: k + 1, changed: [...new Set([...w.changed, k])],
        rev: w.rev + 1, text: t});
      return state();
    }
    if (op === 'proof') {
      next();
      if (w.rev !== arg.rev) return failed(stale);
      const original = inspect(w);
      if (rights.output) proof = {id: randomUUID(), w, original};
      return {page: 'proof', w, original, id: proof?.id};
    }
    if (op === 'put') {
      const p = proof;
      next();
      if (!p || !rights.output || arg.id !== p.id || !equal(p.w, w) || inspect(w) !== p.original)
        return failed('稿、对照或许可变了。没有写，请重新核对。');
      // One empty local slot in the fixture; never overwrite, retry or infer delivery.
      try { fs.writeFileSync(file('out.txt'), w.text, {flag: 'wx'}); }
      catch { return failed('写入未确认，没有重试。稿仍在。'); }
      return {page: 'written', rev: w.rev};
    }
    if (op === 'read') {
      next();
      if (!rights.output || arg.rev !== w.rev) return failed('未能核对这一稿。');
      let data;
      try { data = fs.readFileSync(file('out.txt')); }
      catch { return failed('未读到文件。稿仍在。'); }
      const same = data.equals(Buffer.from(w.text));
      return {page: 'read', same, bytes: data.length, text: same ? data.toString() : null};
    }
    return failed(stale);
  }
  return {act, count: () => turns};
}
module.exports = {seed, desk};
