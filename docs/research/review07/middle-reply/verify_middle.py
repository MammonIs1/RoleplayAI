"""Observed behavior of the baseline, not the behavior desired for release."""
from collections import Counter
import json
from oracle import require

M, V, B = 'messages', 'message_versions', 'branch_messages'
U = 'UNIQUE constraint failed: branch_messages.branchId, branch_messages.position'
SHIFT = 'UPDATE branch_messages SET position = position + 1 WHERE branchId = ? AND position >= ?'
NEXT = '（接着你上一条消息的末尾继续往下写。不要重复已有内容、不要总结、不要从头开始，直接从续写处输出正文。）'
WEST, EAST, OLD, Q, A = '西岸末班。', '东岸首班。', '沿着西堤走，', '还能改期吗？', '改到明天。'
FULL, ASK = '西灯亮时上船。', '我要改签。'
MORE = {'continue', 'menu', 'more-half', 'more-full'}
REGEN = {'regen', 'redo-half'}
DATA = {'inspect', 'cancel', 'preview', 'repair', 'confirm'}


def index(db, table):
    return {r['id']: r for r in db[table]}


def pins(db, bid):
    return sorted((p for p in db[B] if p['branchId'] == bid), key=lambda p: p['position'])


def orphans(db):
    return index(db, M).keys() - {p['messageId'] for p in db[B]}


def history(db, bid):
    ms, vs = index(db, M), index(db, V)
    return [(p, ms[p['messageId']], vs[p['versionId']]) for p in pins(db, bid) if not p['deleted']]


def projection(frame, bid, where):
    page, db = frame['view']['x'], frame['db']
    d = page['detail']
    receipt = frame['stage'].startswith('x-receipt-')
    require(page['busy'] == receipt and page['branch'] == bid and not page['pending'], where)
    if receipt:
        return
    if frame['stage'] == 'confirm':  # Only the deliberately retained owner has not yet reloaded.
        return
    rows = history(db, bid)
    require(page['rows'] == [v['content'] for _, _, v in rows], where)
    for msg, (p, m, v) in zip(d['messages'], rows, strict=True):
        user = m['speakerType'] == 'USER'
        meta = json.loads(v['metadataJson'])
        part = meta.get('partial', False)
        actions = [] if user else ['next', 'redo', 'interrupted'] if part else ['next', 'menu', 'redo']
        require(msg['mid'] == m['id'] == v['messageId'] and msg['vid'] == v['id'] and
                msg['buttons'] == actions and msg['user'] == user and msg['partial'] == part and
                msg['count'] == sum(u['messageId'] == m['id'] for u in db[V]) and
                bool(msg['stats']) == ('stats' in meta), where)


def plus(db, table, row):
    return dict(db, **{table: sorted(db[table] + [row], key=lambda t: json.dumps(t, sort_keys=True))})


def continuation(row, old, f, pos, bid, answer, outcome, error, where):
    # M, V, shift, pin are distinct outer transactions. A lowercase operation must roll back.
    expected = {'collision': 'MVsMVs', 'cut-collision': 'MVs', 'empty': '', 'version': 'MvMVSP',
                'pin': 'MVSpMVSP', 'ack': 'MVSPMVSP', 'cut': 'MVSP', 'ok': 'MVSP'}[outcome]
    units = row['units'][old['units']:f['units']]
    state = old['db']
    part = outcome.startswith('cut')
    mid = vid = None
    for token, unit in zip(expected, units, strict=True):
        events = row['trace'][unit['start']:unit['stop']]
        e, = [e for e in events if e[0] in ('insert', 'update', 'delete')]
        op, table, args, sql, status = e
        fail = token.islower()
        require(events[0] == ['begin', 1] and events[-1] == ['rollback' if fail else 'commit'] and
                unit['failed'] == fail and unit['call'] == f['calls'], where)
        if token == 'M':
            require((op, table, status) == ('insert', M, 'ok') and args['speakerType'] == 'AGENT' and
                    args['id'] not in index(state, M) and args['conversationId'] == state['conversations'][0]['id'], where)
            mid = args['id']
        elif token.upper() == 'V':
            meta = json.loads(args['metadataJson'])
            require((op, table) == ('insert', V) and args['messageId'] == mid and args['id'] not in index(state, V)
                    and args['parentVersionId'] is None and args['source'] == 'AI_GENERATION' and
                    args['modelConfigId'] == 'a' and args['content'] == answer and
                    (meta == {'partial': True} if part else set(meta) == {'stats'}), where)
            vid = args['id']
        elif token.upper() == 'S':
            require((op, table, sql, args) == ('update', B, SHIFT, [bid, pos]), where)
            if not fail:
                moved = [p for p in pins(state, bid) if p['position'] >= pos]
                require(status == len(moved), where)
                state = dict(state, branch_messages=sorted(
                    [dict(p, position=p['position'] + 1) if p in moved else p for p in state[B]],
                    key=lambda t: json.dumps(t, sort_keys=True)))
        else:
            require((op, table, args['messageId'], args['versionId'], args['branchId'], args['position']) ==
                    ('insert', B, mid, vid, bid, pos) and not args['deleted'] and not args['locked'], where)
        if fail:
            require(status == (U if token == 's' else 'fixture refusal'), where)
        elif op == 'insert':
            require(status == 'ok', where)
            state = plus(state, table, args)
        if fail or unit['fault'] == 'ack':
            part = True
        require(unit['db'] == state, ('independent read after', token, where))
    require(state == f['db'] and f['view']['x']['detail']['error'] == error, where)


def repair(row, old, f, bid, where):
    before, db, report = old['db'], f['db'], f['view']['repair']
    stage, key = f['stage'], row['id']
    stale = stage == 'confirm' and key == 'stale-count'
    resume = stage == 'confirm' and key == 'resume-count'
    missing = orphans(before)
    n = 2 if stale else len(missing)
    expected = dict(shown=n, refreshes=int(resume), button=n > 0)
    state = before
    if stage in ('repair', 'confirm'):
        versions = {m: [v for v in before[V] if v['messageId'] == m] for m in missing}
        chosen = {m: max(vs, key=lambda v: v['createdAt']) for m, vs in versions.items() if vs}
        expected.update(fixed=len(chosen), here=len(chosen), skipped=len(missing)-len(chosen), after=len(missing)-len(chosen))
        new = [p for p in pins(db, bid) if p['messageId'] in missing]
        require(len(new) == len(chosen) and {p['messageId'] for p in new} == chosen.keys(), where)
        times = [chosen[p['messageId']]['createdAt'] for p in new]
        require(times == sorted(times), where)
        for p in new:
            require(p['versionId'] == chosen[p['messageId']]['id'] and not p['deleted'] and not p['locked'] and
                    p['position'] == max(q['position'] for q in pins(state, bid)) + 1, where)
            state = plus(state, B, p)
    require(state == db and report == expected, (where, report, expected))


def request(row, old, f, bid, model, target, where):
    stage = f['stage']
    call = row['calls'][old['calls']]
    rows = history(old['db'], bid)
    at = None
    if stage in MORE | REGEN:
        if stage in ('more-half', 'more-full', 'redo-half'):
            target, = [m['id'] for _, m, v in rows if v['content'] == FULL and
                       bool(json.loads(v['metadataJson']).get('partial')) == (stage != 'more-full')]
        i, = [i for i, (_, m, _) in enumerate(rows) if m['id'] == target]
        msg = old['view']['x']['detail']['messages'][i]
        require(('redo' if stage in REGEN else 'menu' if stage == 'menu' else 'next') in msg['buttons'], where)
        at = rows[i][0]['position'] + 1
        rows = rows[:i+(stage in MORE)]
    msgs = [dict(role='user' if m['speakerType'] == 'USER' else 'assistant', content=v['content']) for _, m, v in rows]
    if stage in MORE:
        msgs.append(dict(role='user', content=NEXT))
    if stage == 'again':
        require(old['view']['x']['detail']['retry'], where)
    if stage == 'send':
        require(msgs[-1] == dict(role='user', content=ASK), where)
    require(call['host'] == model + '.invalid' and call['seen'] == old['db'] and
            call['body'] == dict(stream=True, model=model, messages=msgs, stream_options=dict(include_usage=True)), where)
    return at, target


def check_case(case, row, counts):
    key = case['id']
    frames = row['frames']
    expected = ['ready']
    for step in case['steps']:
        if step == 'send':
            expected.extend(['x-receipt-in', 'x-receipt-out'])
        expected.append(step)
    require(row['id'] == key and row['initial'] == {} and [s['stage'] for s in frames] == expected, key)
    start = frames[0]
    west, east = (start['view'][side] for side in ('west', 'east'))
    cfg = {r['model']: r['id'] for r in start['db']['model_configs']}
    bid, model, error = west, 'a', ''
    expected = [(WEST, 0, 0), (OLD, 0, 0)] + [(t, ch == 'x', i == 0)
        for i, (ch, t) in enumerate(zip(case['tail'], (Q, A)))]
    seed = pins(start['db'], west)
    vs = index(start['db'], V)
    target, original = seed[1]['messageId'], seed[1]['versionId']
    require([(vs[p['versionId']]['content'], p['deleted'], p['locked']) for p in seed] == expected and
            [v['content'] for _, _, v in history(start['db'], east)] == [EAST] and
            not orphans(start['db']) and len(seed) + 1 == len(start['db'][V]) == len(start['db'][M]), key)
    ids, pos = zip(*row['before'])
    require(list(pos) == list(range(1, len(seed) + 1)) and
            (ids[-1] < ids[-2]) == case.get('reverse', False), key)
    count = 0
    for i, f in enumerate(frames):
        step, db = f['stage'], f['db']
        page = f['view']['x']
        where = key, i, step
        old = frames[max(i-1, 0)]
        prev = old['db']
        if step in ('east', 'west'):
            bid = east if step == 'east' else west
        if step == 'model':
            model = 'b'
        conv, = db['conversations']
        require(conv['activeBranchId'] == bid and conv['modelConfigId'] == page['model'] == cfg[model], where)
        projection(f, bid, where)
        if step in MORE | REGEN | {'send', 'again'}:
            count += 1
            counts[step] += 1
            answer = FULL if count == 1 and step in MORE | REGEN else f'回信{count}。'
            at, mid = request(row, old, f, bid, model, target, where)
            error = ''
            if step in MORE:
                fault, mode = case.get('fault'), case.get('answer')
                conflict = len(case['tail']) == 2 and not case.get('reverse') and bid == west
                outcome = fault or ('empty' if mode == 'empty' else 'cut-collision' if mode == 'cut' and conflict
                                    else 'cut' if mode else 'collision' if conflict else 'ok')
                cause = {'ok': '', 'cut': 'fixture cut', 'cut-collision': 'fixture cut', 'empty': '模型未返回内容',
                         'version': 'fixture refusal', 'pin': 'fixture refusal', 'ack': 'fixture lost acknowledgement',
                         'collision': U}[outcome]
                counts[outcome] += 1
                if cause:
                    error = '生成错误：' + cause
                continuation(row, old, f, at, bid, '西灯' if mode == 'cut' else answer, outcome, error, where)
            elif step in REGEN:
                a, = [p for p in pins(prev, bid) if p['messageId'] == mid]
                b, = [p for p in pins(db, bid) if p['messageId'] == mid]
                v = index(db, V)[b['versionId']]
                require(v['content'] == answer and v['messageId'] == mid and v['parentVersionId'] == a['versionId']
                        and plus(prev, V, v)[V] == db[V] and prev[M] == db[M] and
                        dict(a, versionId=v['id']) == b and orphans(prev) == orphans(db), where)
            else:
                p = pins(db, bid)[-1]
                v = index(db, V)[p['versionId']]
                require(v['content'] == answer and v['messageId'] == p['messageId'] and v['modelConfigId'] == model
                        and p['position'] == pins(prev, bid)[-1]['position'] + 1 and
                        len(prev[M]) + 1 == len(db[M]) and orphans(prev) == orphans(db), where)
                require(len(db['generation_stats']) == len(prev.get('generation_stats', [])) + 1 and
                        any(s['messageId'] == p['messageId'] and s['model'] == model for s in db['generation_stats']), where)
        elif step in DATA:
            repair(row, old, f, bid, where)
            if step not in ('preview', 'confirm'):
                error = ''
            if step in ('repair', 'confirm'):
                counts['approved'] += 1
                counts['fixed'] += f['view']['repair']['fixed']
                counts['skipped'] += f['view']['repair']['skipped']
        elif step in ('fresh', 'dismiss', 'revise', 'x-receipt-out'):
            require(prev == db, where)
            if step in ('fresh', 'dismiss'):
                error = ''
        elif step == 'x-receipt-in':
            p, m, v = history(db, bid)[-1]
            require(m['speakerType'] == 'USER' and v['content'] == ASK and prev[B] != db[B] and
                    plus(plus(plus(prev, M, m), V, v), B, p) == db, where)
        elif step == 'discard':
            require(bid == east and db[M] == prev[M] and db[V] == prev[V] and
                    db[B] == [p for p in prev[B] if p['branchId'] != west] and
                    db['branches'] == [b for b in prev['branches'] if b['id'] != west] and
                    orphans(db) == orphans(prev) | {p['messageId'] for p in seed}, where)
        elif step.startswith('drop-') or step == 'undo':
            a, = [p for p in pins(prev, bid) if p not in db[B]]
            b, = [p for p in pins(db, bid) if p not in prev[B]]
            v = index(db, V)[a['versionId']]
            require(b == dict(a, deleted=int(step != 'undo')) and prev[M] == db[M] and prev[V] == db[V] and
                    v['content'] == (Q if step == 'drop-question' else FULL) and
                    bool(json.loads(v['metadataJson']).get('partial')) == (step in ('drop-half', 'undo')), where)
        elif step == 'restore':
            require(pins(db, west) == seed and db[V] == prev[V] and db[M] == prev[M] and
                    pins(prev, west)[1]['versionId'] != original, where)
        require(count == f['calls'] and page['detail']['error'] == error and
                page['detail']['retry'] == page['detail']['dismiss'] == bool(error), (where, error))
        if step not in ('send', 'again'):
            require(prev.get('generation_stats') == db.get('generation_stats'), where)
        if step in ('model', 'east', 'west'):
            require(all(prev[t] == db[t] for t in (M, V, B)), where)
    require(count == len(row['calls']) and frames[-1]['db'] == row['final'] and
            frames[-1]['units'] == len(row['units']), key)
    deletes = [e for e in row['trace'] if e[0] == 'delete']
    require([(e[1], e[2], e[-1]) for e in deletes] ==
            ([(B, [west], 4), ('branches', [west], 1)] if 'discard' in case['steps'] else []), key)
    if key.startswith('discard') or key == 'keep':
        contents = [m['content'] for m in row['calls'][-1]['body']['messages']]
        selected = {'discard-repair': [WEST, OLD, Q, A], 'discard-revision': [WEST, Q, A, FULL],
                    'discard-mixed': [WEST, OLD, Q, A, FULL, FULL]}.get(key, [])
        require(contents == [EAST, *selected, ASK], (key, contents))


def verify(cases, rows, root):
    counts = Counter()
    for case, row in zip(cases, rows, strict=True):
        check_case(case, row, counts)
        last = row['final']
        n = sum(m['content'] == FULL for c in row['calls'] for m in c['body']['messages'])
        print(f"{case['id']}: calls={len(row['calls'])} unattached={len(orphans(last))} full-in-bodies={n}")
    print('cases, frames, calls:', len(rows), sum(len(r['frames']) for r in rows), sum(len(r['calls']) for r in rows))
    print('actions:', sorted(counts.items()))
