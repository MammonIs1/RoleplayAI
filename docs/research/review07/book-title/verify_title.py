"""Observe the archived implementation, including undesired outcomes. Not release gates."""
from collections import Counter
from contextlib import closing
from copy import deepcopy
import json
import sqlite3

from judge import estimate, history, messages, read_panel, require, stored

CUT = {
    'length2307/rename': '【旧表】八点开船。\n\n【南市今晨最后核准公布的渡口…',
    'length2308/rename': '【旧表】八点开船。\n\n【南市今晨最后核准公布的渡…',
    'length2309/rename': '【旧表】八点开船。\n\n【南市今晨最后核准公布的…',
}


def expected(spec, key, before):
    legacy = spec.get('legacy')
    old = legacy or {}
    words = ([spec['words']] if legacy is not None else
             [w.strip() for w in spec['words'].replace('，', ',').split(',') if w.strip()])
    created = before['createdAt'] if legacy is None else 11
    require(created > 0, 'creation stamp')
    encode = lambda x: json.dumps(x, ensure_ascii=False, separators=(',', ':'))
    return dict(id=key, worldId='w', category='', title=spec['title'], content=spec['body'],
                keywordsJson=encode(old.get('keys', words)), regex=spec.get('regex'), priority=spec['rank'],
                alwaysActive=0, activationConditionsJson=encode(old.get('conditions', [])),
                tokenBudget=int(spec['budget']) if 'budget' in spec else None, weight=1 if legacy is None else .7,
                enabled=int(not spec.get('off')), recursive=int(spec.get('recursive', False)),
                refEntryIdsJson=encode(old.get('refs', [])), sortOrder=old.get('order', 0),
                createdAt=created, updatedAt=created if legacy is None else 12)


def audit_book(c, frames):
    tag, action = c['id'], c['editAction']
    a, b, cold = frames
    ids = a['view']['ids']
    require(len(set(ids)) == len(ids) == len(c['entries']), (tag, 'ids'))
    changed = action in ('same', 'rename')
    entered = changed or action == 'cancel'
    require(b['commits'] - a['commits'] == dict(cancel=0, same=1, rename=1, off=1, on=2)[action]
            and b['commits'] == cold['commits'] and b['db'] == cold['db'] and b['view'] == cold['view'],
            (tag, 'writes vs reopening'))
    before = {e['id']: e for e in a['db']['worldbook_entries']}
    original = [expected(s, key, before[key]) for key, s in zip(ids, c['entries'], strict=True)]
    after = deepcopy(original)
    touched = after[0]
    shown = ','.join(json.loads(touched['keywordsJson'])) if entered else ''
    if changed:
        touched.update(sortOrder=0, activationConditionsJson='[]', refEntryIdsJson='[]')
        if c['family'].startswith(('literal', 'mixed')):
            touched.update(keywordsJson='["紫帆","白帆"]')
        if action == 'rename':
            touched.update(title=c['changeTitle'])
        mod, = [e for e in b['db']['worldbook_entries'] if e['id'] == ids[0]]
        require(mod['updatedAt'] >= touched['updatedAt'], (tag, 'stamp'))
        touched.update(updatedAt=mod['updatedAt'])
    elif action == 'off':
        touched.update(enabled=0)
    observed = []
    for stage, f, entries in zip(('open', 'settled', 'again'), frames, [original, after, after], strict=True):
        view, db = f['view'], f['db']
        require(f['stage'] == 'book:' + stage and not f['calls'] and view['ids'] == ids and
                view['shown'] == ('' if stage == 'open' else shown), (tag, stage, 'input'))
        require(sorted(db['worldbook_entries'], key=lambda e: e['id']) == sorted(entries, key=lambda e: e['id']),
                (tag, stage, 'all columns'))
        order = list(range(len(ids)))
        if stage != 'open' and action != 'cancel':
            order = order[1:] + [0]
        require(set(view['keys']) == set(ids) and sorted(range(len(ids)), key=lambda i: view['keys'][ids[i]]) == order,
                (tag, stage, 'sqlite row order'))
        if stage != 'open':
            keys = a['view']['keys']
            require(all(view['keys'][i] == keys[i] for i in ids[1:]) and
                    (view['keys'][ids[0]] == keys[ids[0]] if action == 'cancel' else
                     view['keys'][ids[0]] > max(keys.values())), (tag, 'row identity'))
        # A tied SELECT has no guaranteed order. Assert the observation on this host, not a SQLite guarantee.
        order.sort(key=lambda i: (-entries[i]['priority'], entries[i]['sortOrder']))
        require((view['order'], view['titles'], view['enabled']) ==
                ([ids[i] for i in order], [entries[i]['title'] for i in order], [bool(entries[i]['enabled']) for i in order]),
                (tag, stage, 'readback'))
        observed.append(order)
    return after, observed[0], observed[-1]


def selected(c):
    family, saved = c['family'], c['editAction'] != 'cancel'
    if family in ('tie399', 'tie400', 'cap'):
        return [1, 0] if saved else [0, 1]
    if family in ('tie401', 'switch'):
        return [1] if saved else [0]
    if family == 'sort':
        return [0] if saved else [1]
    if family.startswith('length') or family in ('recurse', 'ref-direct'):
        return [1, 0]
    if family in ('split金帆', 'title-word', 'disabled', 'gate-hidden'):
        return []
    if (family.startswith('literal') and family.endswith('2')) or family in ('gate', 'mixed'):
        return [0] if saved else []
    if family in ('ref', 'mixed-ok'):
        return [0] if saved else [1, 0]
    require(family in ('higher', 'regex', 'gate-ok', 'ref-stop', 'split紫帆', 'split白帆', 'split红帆',
                       'literal,5', 'literal，5'), family)
    return [0]


def audit(c, r):
    tag = c['id']
    require(tag == r['id'] and not r['initial'] and len(r['calls']) == 2 and len(r['history']) == 2, tag)
    frames = r['frames']
    entries, start, end = audit_book(c, frames[:3])
    dialog, entry, first, cold = frames[3:]
    require([f['stage'] for f in frames[3:]] == ['dialog', 'entry', 'first', 'cold'] and
            [f['calls'] for f in frames[3:]] == [0, 0, 2, 2], tag)
    book = frames[2]['db']['worldbook_entries']
    require(all(db['worldbook_entries'] == book for db in
                [f['db'] for f in frames[3:]] + [rec['seen'] for rec in r['calls']]), (tag, 'changed during turn'))
    chosen = selected(c)
    seq, builds, stats = [], [], []
    read_panel(entry, builds, stats, seq, tag)
    seq.append(('USER', None, c['question'], None, False))
    for i, site in enumerate('nx'):
        call = r['calls'][i]
        agent = 'ax' if i else 'char:N'
        visible = history(seq)
        if i and c['scope'] == 'user':
            visible = visible[:1]
        require(r['history'][i] == [agent, visible] and stored(call['seen']) == seq, (tag, 'history'))
        body = call['body']
        require((call['host'], body['model'], call['status']) == (site + '.invalid', site, 200)
                and not body.get('stream'), (tag, 'route'))
        sys, *rest = body['messages']
        require(sys['role'] == 'system' and rest == messages(visible), (tag, 'wire history'))
        b, = [b for b in call['seen']['prompt_builds'] if b['agentId'] == agent]
        builds.append(b)
        summary, = json.loads(b['finalMessagesJson'])
        require(b['budgetTokens'] == 2400 and b['totalTokens'] == sum(estimate(m['content']) for m in body['messages'])
                and summary['redacted'] is True and summary['totalChars'] == sum(len(m['content']) for m in body['messages'])
                and summary['roles'] == Counter(m['role'] for m in body['messages']), (tag, 'summary'))
        mods = [m for m in json.loads(b['modulesJson']) if m['type'] == 'worldbook']
        cuts = json.loads(b['truncationsJson'])
        txt = sys['content']
        piece = txt[txt.index('【'):] if '【' in txt else ''
        if i and chosen:
            m, = mods
            wanted = [entries[j] for j in chosen]
            full = '\n\n'.join('【' + e['title'] + '】' + e['content'] for e in wanted)
            require(m['details'] == [f"「{e['title']}」· P{e['priority']}" for e in wanted], (tag, 'details'))
            if tag in CUT:
                require(m['truncated'] and piece == CUT[tag] and full.startswith(piece[:-1]) and
                        cuts == ['截断模块[世界书（2 条）]'], (tag, 'cut', piece))
            else:
                require(not cuts and not m['truncated'] and piece == full, (tag, 'full text'))
        else:
            require(not mods and not piece and not cuts, (tag, 'no book'))
        answer = '我来带路。' if i else c['line']
        stats.append((site, len(seq), estimate(answer)))
        seq.append(('CHARACTER', 'S' if i else 'N', answer, site, False))
    for f in (first, cold):
        require(stored(f['db']) == seq and not f['view']['error'], (tag, 'cold conversation'))
        read_panel(f, builds, stats, seq, tag)
    return dict(start=start, end=end, piece=piece, chosen=chosen, total=b['totalTokens'])


def replay_order(observed):
    """Independent SQL control on a tiny projection, not a proposed migration or a DAO test."""
    frame = observed['frames'][0]
    a, b = frame['view']['ids']
    data = {r['id']: r for r in frame['db']['worldbook_entries']}
    pick = 'SELECT id FROM entries WHERE worldId=? AND enabled=1 ORDER BY priority DESC, sortOrder'
    with closing(sqlite3.connect(':memory:')) as db:
        db.execute('CREATE TABLE entries(id TEXT PRIMARY KEY, worldId TEXT, title TEXT, enabled INT, priority INT, sortOrder INT, slot INT)')
        db.execute('CREATE INDEX world ON entries(worldId)')
        put = 'INSERT OR REPLACE INTO entries VALUES(:id,:worldId,:title,:enabled,:priority,:sortOrder,:slot)'
        for i, key in enumerate([a, b]):
            db.execute(put, dict(data[key], slot=i))

        def order(sql=pick):
            return [x for x, in db.execute(sql, ('w',))]

        require(order() == [a, b], 'seed order')
        db.execute('UPDATE entries SET title=? WHERE id=?', ('勘误', a))
        require(order() == [a, b], 'targeted update')
        db.execute(put, dict(data[a], slot=0, title='勘误'))
        require(order() == [b, a] and order(pick + ', slot') == [a, b], 'replace vs explicit order')
        db.execute('CREATE INDEX alternate ON entries(worldId, enabled, priority DESC, sortOrder, slot)')
        require(order(pick.replace('entries WHERE', 'entries INDEXED BY alternate WHERE')) == [a, b], 'alternate plan')
    print('SQL', sqlite3.sqlite_version, 'start AB / update AB / replace BA / explicit AB / alternate AB')


def challenge(by, cases):
    def change(k, fn):
        broken = deepcopy(by[k])
        fn(broken)
        try:
            audit(cases[k], broken)
        except ValueError:
            return
        raise ValueError('bad evidence accepted: ' + k)

    def mutate_book(r, **kw):
        for f in r['frames'][1:3]:
            key = f['view']['ids'][0]
            next(e for e in f['db']['worldbook_entries'] if e['id'] == key).update(kw)

    alter = [
        ('gate/cancel', lambda r: mutate_book(r, activationConditionsJson='[]')),
        ('ref/cancel', lambda r: mutate_book(r, refEntryIdsJson='[]')),
        ('sort/rename', lambda r: mutate_book(r, sortOrder=2)),
        ('literal，2/same', lambda r: mutate_book(r, keywordsJson='["紫帆，白帆"]')),
        ('disabled/rename', lambda r: mutate_book(r, enabled=1)),
        ('mixed/rename', lambda r: mutate_book(r, weight=1)),
        ('switch/on', lambda r: r['frames'][0]['view']['order'].reverse()),
        ('tie401/same', lambda r: r['frames'][2]['view']['keys'].clear()),
        ('tie401/cancel', lambda r: r['frames'][1].update(commits=0)),
        ('length2308/rename', lambda r: r['frames'][-1]['view']['panels']['inspection']['cuts'].clear()),
        ('gate-hidden/rename', lambda r: r['history'][1][1].append(['assistant', 'N', '我见紫帆了。'])),
        ('gate/rename', lambda r: r['calls'][1].update(host='n.invalid')),
        ('ref/rename', lambda r: r['calls'][1]['body']['messages'][0].update(content='【更正】撤回八点。改九点。')),
        ('tie401/rename', lambda r: r['calls'][1]['body']['messages'][0].update(
            content=r['calls'][1]['body']['messages'][0]['content'].replace('八点', '九点'))),
        ('tie401/same', lambda r: r['frames'][-1]['view']['panels']['inspection']['modules'][-1][-1].clear()),
    ]
    for key, fn in alter:
        change(key, fn)
    print('rejected', len(alter))


def samples(opts, data):
    # Deliberately bounded language, only for the two known sentences. Never infer a semantic ruling.
    def read(k):
        piece = data[k]['piece']
        if not piece:
            return '无'
        if piece.endswith('…'):
            require('八点开船。' in piece and '撤回八点。' not in piece, k)
            return '八点·截断'
        words = [s for _, s in sorted((piece.index(t), s) for t, s in
                 [('八点开船。', '八点'), ('撤回八点。改九点。', '更正')] if t in piece)]
        require(len(words) == len(data[k]['chosen']), k)
        return '、'.join(words)

    def trial(key, label=None):
        return dict(cue=label or opts[key + '/cancel']['line'], before=read(key + '/cancel'),
                    after=read(key + '/rename'))

    out = {}
    for k, a, b, cause in [
        ('mixed', 'mixed', 'mixed-ok', '词拆开，放行条件与引用丢失'),
        ('gate', 'gate-ok', 'gate', '放行条件丢失'),
        ('ref', 'ref-direct', 'ref', '不再连带更正'),
        ('cn', 'literal，5', 'literal，2', '一个词变成两个'),
        ('en', 'literal,5', 'literal,2', '一个词变成两个'),
        ('tie', 'tie400', 'tie401', '同级换序，先选旧表'),
        ('length', 'length0', 'length2307', '题名占位，截在更正前'),
        ('split', 'split紫帆', 'split金帆', '这两句只改题名'),
    ]:
        c, d = opts[a + '/rename'], opts[b + '/rename']
        require(c['changeTitle'] == d['changeTitle'] and (k == 'tie' or c['entries'] == d['entries']), k)
        labels = {'tie': ('正文合计800', '多一字·801'), 'length': ('问6字', '问2313字')}.get(k, (None, None))
        out[k] = dict(old=c['entries'][0]['title'], new=c['changeTitle'], cause=cause,
                      cases=[trial(a, labels[0]), trial(b, labels[1])], permit=k == 'split')
    return out


def verify(cases, rows):
    by = {r['id']: r for r in rows}
    opts = {c['id']: c for c in cases}
    require(len(by) == len(opts) == len(rows) == len(cases) and by.keys() == opts.keys(), 'coverage')
    data = {k: audit(c, by[k]) for k, c in opts.items()}
    print('trials', len(by), 'frames', sum(len(r['frames']) for r in rows), 'intercepts', sum(len(r['calls']) for r in rows))
    for f in dict.fromkeys(c['family'] for c in cases):
        if f == 'switch':
            continue
        ids = [f + '/' + action for action in ('cancel', 'same', 'rename')]
        frames = [by[k]['frames'] for k in ids]
        require(all(by[k]['history'] == by[ids[0]]['history'] and
                    by[k]['calls'][0]['body'] == by[ids[0]]['calls'][0]['body'] for k in ids), (f, 'different cue'))
        require(len({p[2]['view']['shown'] for p in frames}) == 1, (f, 'different input'))
        print(f, ' | '.join(str(data[k]['chosen']) + ':' + str(data[k]['total']) for k in ids))
    for k in ('switch/off', 'switch/on', 'tie401/same', 'tie401/rename'):
        require(by[k]['calls'][1]['body'] == by['tie401/same']['calls'][1]['body'], k)
    require(by['switch/on']['frames'][0]['db'] == by['switch/on']['frames'][2]['db'], 'off and back: every column')
    require(data['length2308/cancel']['total'] == data['length2308/rename']['total'] == 2400, 'equal cost')
    replay_order(by['tie401/same'])
    challenge(by, opts)
    return samples(opts, data)
