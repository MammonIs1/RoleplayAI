// One synthetic paragraph, one local attempt. No real provider or background service.
'use strict';
const fs = require('node:fs');
const {randomUUID} = require('node:crypto');
const {isDeepStrictEqual: equal} = require('node:util');
const {desk} = require('../my-line/desk.cjs');

const recipient = '校读助手';
const purpose = '只看这段，八点能认作开演时间吗？';
const reply = '八点是入场时间，未写开演时间。';

function mailbox(dir, rights, receive) {
  const here = desk(dir, rights);
  const file = key => `${dir}/${key}`;
  const read = key => fs.existsSync(file(key)) ? JSON.parse(fs.readFileSync(file(key))) : null;
  function replace(key, value) {
    const tmp = file(randomUUID());
    fs.writeFileSync(tmp, JSON.stringify(value), {flag: 'wx'});
    fs.renameSync(tmp, file(key));
  }
  // Bind in place, once, at the transition from the previous editor. The original
  // experiment's draft has no identity. Its range is NOT an identity for a copy.
  function link() {
    const d = read('draft');
    if (!rights.independent || !d || d.rev !== 2 || d.owner || read('mail') || read('notice'))
      throw Error('need the detached edited draft');
    replace('draft', {...d, owner:randomUUID()});
  }
  const visible = (d, m) => d?.owner && rights.independent && rights.review &&
    (!m || (m.owner === d.owner && m.grant === rights.grant));
  const safe = d => ({rev:d.rev, text:d.text, cursor:d.cursor});
  const issue = reason => ({issue:reason});
  const stale = () => issue('稿或许可已变。没有写入，请重新核对。');
  function inspect(d, m) {
    return {rev:m.rev, recipient, purpose, reply:m.reply,
      past:rights.keep ? m.past : null, used:d.chosen === m.id,
      canAppend:!!m.reply && !d.chosen && d.rev === m.rev && rights.append};
  }
  let ticket;
  function act(op, arg = {}) {
    const d = read('draft'), m = read('mail'), t = ticket;
    ticket = undefined;
    if (!d?.owner || !rights.independent) return stale();
    const allowed = visible(d,m);
    // Withdrawing review does not withdraw the independently held draft, or
    // erase the fact that it already had an attempt and allow another one.
    if (op === 'state') return {draft:safe(d), blocked:!allowed, chosen:!!d.chosen,
      note:allowed && m ? {rev:m.rev, arrived:!!m.reply, used:d.chosen === m.id} : null};
    if (op === 'save' && !d.chosen) {
      const saved = here.act('save', {rev:arg.rev, text:arg.text});
      if (saved.problem) return issue(saved.problem);
      return saved.w ? act('state') : stale();
    }
    if (!allowed) return stale();
    if (!m) {
      if (op === 'address' && arg.rev === d.rev && (!arg.keep || rights.keep)) {
        ticket = {op, id:randomUUID(), d, grant:rights.grant, keep:!!arg.keep};
        return {id:ticket.id, rev:d.rev, recipient, purpose, text:d.text, keep:ticket.keep};
      }
      if (op !== 'give' || t?.op !== 'address' || t.id !== arg.id || !equal(t.d,d) ||
          t.grant !== rights.grant || (t.keep && !rights.keep)) return stale();
      const id = randomUUID();
      // Record before invoking. No automatic replay on a later read.
      replace('mail', {id, owner:d.owner, grant:t.grant, rev:d.rev, reply:null,
        past:t.keep ? d.text : null});
      receive(id, {recipient, purpose, text:d.text});
      return act('state');
    }
    if (op === 'read' && arg.rev === d.rev) return inspect(d,m);
    if (op === 'append' && inspect(d,m).canAppend && arg.rev === d.rev) {
      const text = d.text + '\n' + m.reply;
      ticket = {op, id:randomUUID(), d, m, text, grant:rights.grant};
      return {id:ticket.id, rev:d.rev + 1, text};
    }
    if (op === 'choose' && t?.op === 'append' && arg.id === t.id && equal(t.d,d) &&
        equal(t.m,m) && inspect(d,m).canAppend && rights.grant === t.grant) {
      // The choice and the new text share a single rename, not two acknowledgments.
      replace('draft', {...d, text:t.text, rev:d.rev + 1, cursor:t.text.length, chosen:m.id});
      return act('state');
    }
    return stale();
  }
  function arrive(id) {
    const d = read('draft'), m = read('mail');
    if (!m || !visible(d,m) || m.id !== id || m.reply) return false;
    replace('mail', {...m,reply});
    return true;
  }
  return {link, act, arrive};
}
module.exports = {mailbox};
