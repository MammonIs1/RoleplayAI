"""Assertions about observed behaviour, including counterexamples. Not release criteria."""
from collections import Counter
from copy import deepcopy
import json

from verify_second import rows as stored, history, messages, FOLLOW, CONTINUE, FULL, require

WORD = '紫帆'
OLD = '【旧表】八点开船。'
TITLE = '【改时】'
NEW = '撤回八点。改九点。'
REPLY = '我来带路。'


def estimate(s):
    cjk = sum(ord(ch) >= 0x2e80 for ch in s)
    return cjk + (len(s) - cjk + 3)//4


def read_panel(frame, builds, statistics, seq, desc):
    view, db = frame['view'], frame['db']
    panel = view['panels']
    pins = sorted(db.get('branch_messages', []), key=lambda p: p['position'])
    who = {'USER': '我', 'CHARACTER': '角色', 'AGENT': '智能体'}
    require(panel['context'] == [[p['position'], who[k], estimate(s), s[:80]]
            for p, (k, _, s, _, _) in zip(pins, seq, strict=True)], (desc, 'preview'))
    for snap, p, (kind, role, s, _, _) in zip(view['rows'], pins, seq, strict=True):
        require((snap['text'], snap['id'], snap['type'], snap['version'], snap['mid']) ==
                (s, role or '', kind, p['versionId'], p['messageId']), (desc, 'line'))
    require(sorted(db.get('prompt_builds', []), key=lambda b: b['builtAt']) == builds, (desc, 'records'))
    actual = db.get('generation_stats', [])
    expected = Counter((site, 'p'+site, 'm'+site, pins[index]['messageId'] if index is not None else None,
                        index is None, size, size) for site, index, size in statistics)
    require(Counter((s['model'], s['providerId'], s['modelConfigId'], s['messageId'], bool(s['errorCategory']),
                     s['completionTokens'], s['totalTokens']) for s in actual) == expected, (desc, 'usage'))
    caption = f'本会话 {len(statistics)} 轮 · {sum(v or 0 for _, _, v in statistics)} tok'
    require(view['stats'] == (caption if statistics else ''), (desc, view['stats'], caption))
    ins = panel['inspection']
    if not builds:
        require(ins is None, desc)
        return
    b = builds[-1]
    mods = [[m['title'], m['tokens'], m['truncated'], m['details']] for m in json.loads(b['modulesJson'])]
    require(ins == dict(time=b['builtAt'], tokens=b['totalTokens'], budget=2400, modules=mods,
                        cuts=json.loads(b['truncationsJson']), excerpts=['[] ']), (desc, 'inspector'))


def audit(case, row):
    key = case['id']
    frames, calls, turns = iter(row['frames']), iter(row['calls']), iter(row['history'])
    seq, builds, stats, marks = [], [], [], []
    done = 0
    target = case['target']

    def frame(step, error=False):
        f = next(frames)
        desc = key, step
        require(f['stage'] == step and f['calls'] == done and stored(f['db']) == seq, (desc, 'timeline'))
        if step != 'dialog' and not step.startswith('half-'):
            read_panel(f, builds, stats, seq, desc)
            require(bool(f['view']['error']) == error == f['view']['retry'], (desc, 'error flag'))
        return f

    def call(site, status, single=False):
        nonlocal done
        done += 1
        rec = next(calls)
        body = rec['body']
        require(rec['host'] == site+'.invalid' and body['model'] == site and rec['status'] == status and
                bool(body.get('stream')) == single and stored(rec['seen']) == seq and
                len(rec['seen'].get('generation_stats', [])) == len(stats), (key, done, 'attempt'))
        prior = sorted(rec['seen']['prompt_builds'], key=lambda b: b['builtAt'])
        if single:
            require(prior == builds, (key, 'single should not add build'))
        else:
            b = prior[-1]
            require(prior[:-1] == builds and (not builds or b['builtAt'] > builds[-1]['builtAt']) and
                    b['budgetTokens'] == 2400 and b['agentId'] == ('ax' if site == 'x' else 'char:N'),
                    (key, done, 'per-attempt build'))
            builds.append(b)
            summary, = json.loads(b['finalMessagesJson'])
            msgs = body['messages']
            require(set(summary) == {'redacted', 'count', 'roles', 'totalChars', 'note'} and summary['redacted'] is True and
                    summary['count'] == len(msgs) and summary['roles'] == Counter(m['role'] for m in msgs) and
                    summary['totalChars'] == sum(len(m['content']) for m in msgs) and
                    b['totalTokens'] == sum(estimate(m['content']) for m in msgs), (key, done, 'summary vs wire'))
        return body['messages']

    def group():
        for site in 'nx':
            x = site == 'x'
            visible = history(seq)
            if x and case['scope'] in ('user', 'assistant'):
                visible = [m for m in visible if m[0] == case['scope'] or m[1] == 'S']
            require(next(turns) == ['ax' if x else 'char:N', visible], (key, 'visibility'))
            denied = done+1 == case['fail']
            msgs = call(site, 400 if denied else 200)
            system = msgs[0]['content'] if msgs and msgs[0]['role'] == 'system' else ''
            sent = msgs[1:] if system else msgs
            expected = messages(visible)
            if case['suffix'] and visible[-1][0] == 'user':
                expected[-1]['content'] += '\n只报潮时。'
            if key == 'pad-2390':
                expected = expected[-1:] if x else expected
            require(sent == expected, (key, done, 'history on wire'))
            current = builds[-1]
            book = [m for m in json.loads(current['modulesJson']) if m['type'] == 'worldbook']
            if x:
                reason = check_book(case, visible, system, book, current)
                marks.append(reason)
            else:
                require(not book and OLD not in system and TITLE not in system, (key, 'north world'))
            if denied:
                stats.append((site, None, None))
            else:
                answer = REPLY if x else case['line'] if done == 1 else '我在北渡等。'
                stats.append((site, len(seq), estimate(answer)))
                seq.append(('CHARACTER', 'S' if x else 'N', answer, site, False))

    require(row['id'] == key and not row['initial'], key)
    frame('dialog')
    frame('entry')
    seq.append(('USER', None, case['question'], None, False))
    group()
    first = frame('first', bool(case['fail']))
    initial = seq[target]
    for step in case['steps']:
        error = False
        if step in ('retry', 'public', 'ask'):
            if step == 'ask':
                seq.append(('USER', None, FOLLOW, None, False))
            group()
        elif step in ('redo', 'more'):
            site = case['model']
            error = not site or case['result'] == 'reject'
            if site:
                expected = messages(history(seq[:target+(step == 'more')]))
                if step == 'more':
                    expected.append(dict(role='user', content=CONTINUE))
                require(call(site, 400 if error else 200, True) == expected, (key, step, 'single'))
            if not error:
                frame('half-' + step)
                if step == 'redo':
                    seq[target] = ('CHARACTER', initial[1], FULL[step], site, False)
                else:
                    seq.append(('AGENT', initial[1], FULL[step], site, False))
        elif step == 'back':
            seq[target] = initial
        else:
            require(step in ('open', 'cold'), step)
        f = frame(step, error)
        if step == 'back':
            require(f['view']['rows'][target]['version'] == first['view']['rows'][target]['version'], key)
    require(not list(frames) and not list(calls) and not list(turns) and row['final'] == f['db'] and
            len(row['plans']) == len(marks) and all(p['turns'] == ['char:N', 'ax'] for p in row['plans']), key)
    return marks


def check_book(c, hist, system, book, build):
    key = c['id']
    hit = c['enabled'] and any(WORD in s for _, _, s in hist[-8:])
    if not hit or key in ('pad-2332', 'pad-2333', 'pad-2390'):
        require(not book and '【' not in system, (key, 'unexpected book'))
        if hit:
            require(any('移除模块[世界书' in item for item in json.loads(build['truncationsJson'])), key)
        return 'removed' if hit else 'none'
    m, = book
    short = key in ('pad-2310', 'pad-2311', 'pad-2323', 'pad-2324', 'pad-2325')
    details = ['「旧表」· P20'] + ([] if key == 'heavy' else ['「改时」· P10'])
    require(m['details'] == details and m['truncated'] == short, (key, 'book receipts'))
    full = OLD + ('\n\n' + TITLE + c['tail'] if key != 'heavy' else '')
    body = system[system.index('【'):]
    if short:
        require(body.endswith('…') and full.startswith(body[:-1]) and c['tail'] not in body, (key, body))
        return 'cut'
    require(body == full, (key, 'material'))
    return 'old' if key == 'heavy' else 'full'


def compare(by):
    def measured(key):
        v = by[key]['frames'][-1]['view']
        p = v['panels']
        return [p['context'], {k: s for k, s in p['inspection'].items() if k != 'time'}, v['stats'],
                [(m['type'], m['id'], m['text']) for m in v['rows']], [c['body'] for c in by[key]['calls']]]

    for a, b, matches in [('both', 'other-time', '11110'), ('no-route', 'redo-denied', '11110'),
                          ('back-first', 'back-last', '10110'), ('past-control', 'past-preview', '10100'),
                          ('ninth', 'ninth-no-user', '10110'), ('ninth', 'ninth-no-peer', '10110')]:
        same = ''.join('1' if x == y else '0' for x, y in zip(measured(a), measured(b), strict=True))
        require(same == matches, (a, b, same))
    for a, b in zip(by['both']['calls'], by['other-time']['calls'], strict=True):
        for field in ('modulesJson', 'finalMessagesJson', 'totalTokens', 'truncationsJson', 'agentId'):
            def summaries(call):
                return [s[field] for s in sorted(call['seen']['prompt_builds'], key=lambda s: s['builtAt'])]
            require(summaries(a) == summaries(b), field)
    require(len(by['no-route']['calls']) == 2 and len(by['redo-denied']['calls']) == 3, 'attempt count')
    for key, rank in [('eighth', 8), ('ninth', 9), ('ninth-no-user', 7), ('ninth-no-peer', 0)]:
        row = by[key]
        h = row['history'][-1][1]
        ranks = [i for i, (_, _, w) in enumerate(reversed(h), 1) if WORD in w]
        require(ranks == ([rank] if rank else []), (key, ranks))
        m = row['calls'][-1]['body']['messages']
        require(any(WORD in msg['content'] for msg in m) == bool(rank) and (NEW in m[0]['content']) ==
                (rank in (7, 8)), key)
    for key in ('same-station', 'more', 'replace', 'no-route', 'redo-denied'):
        frames = [f for f in by[key]['frames'] if f['stage'] in ('first', 'open')]
        require(len(frames) == 2 and frames[0]['db']['prompt_builds'] == frames[1]['db']['prompt_builds'] and
                frames[0]['db']['generation_stats'] == frames[1]['db']['generation_stats'], key)


def challenge(cases, by):
    def bogus(key, change):
        r = deepcopy(by[key])
        change(r)
        try:
            audit(cases[key], r)
        except ValueError:
            return
        raise ValueError('unexpected agreement ' + key)

    def panel(r):
        return r['frames'][-1]['view']['panels']

    edits = [
        ('both', lambda r: panel(r)['context'][0].__setitem__(1, '角色')),
        ('past-preview', lambda r: panel(r)['context'][1].__setitem__(3, WORD)),
        ('both', lambda r: panel(r)['inspection'].update(excerpts=['[user] 另问'])),
        ('pad-2323', lambda r: panel(r)['inspection']['modules'][-1][-1].pop()),
        ('pad-2311', lambda r: panel(r)['inspection']['cuts'].clear()),
        ('scope', lambda r: r['history'][1][1].append(['assistant', 'N', WORD])),
        ('both', lambda r: r['calls'][-1]['body']['messages'][0].update(content='')),
        ('denied', lambda r: r['calls'][1].update(status=200)),
        ('back-last', lambda r: r['calls'][-1]['body']['messages'][2].update(content=WORD)),
        ('no-route', lambda r: r['frames'][-1]['view'].update(error='试件错误')),
        ('same-station', lambda r: r['calls'][2].update(host='d.invalid')),
        ('more', lambda r: r['frames'][-1]['db']['generation_stats'].pop()),
        ('again', lambda r: r['frames'][-1]['view'].update(stats='本会话 2 轮 · 0 tok')),
        ('both', lambda r: r['calls'][0]['seen']['prompt_builds'][0].update(finalMessagesJson='[{}]')),
    ]
    for key, mutate in edits:
        bogus(key, mutate)
    return len(edits)


def cause(row, key, rank, origin):
    # Fixture-specific sufficiency checks. A token count, a title or a string match alone
    # must never confer a version, an actor, a reason for exclusion or a permission.
    last = row['calls'][-1]
    db = last['seen']
    x, = db['agents']
    require(x['id'] == 'ax' and x['characterId'] == 'S', key)
    entries = db['worldbook_entries']
    require(len(entries) == 2 and all(e['enabled'] and json.loads(e['keywordsJson']) == [WORD] and
            not e['regex'] and not e['alwaysActive'] and not e['recursive'] and not e['tokenBudget'] and
            not json.loads(e['activationConditionsJson']) and not json.loads(e['refEntryIdsJson']) for e in entries), key)
    if key == 'back-last':
        def selected(snap):
            return sorted(snap['branch_messages'], key=lambda m: m['position'])[1]
        a, b, c = [selected(d) for d in [row['frames'][2]['db'], db, row['final']]]
        require(a['messageId'] == b['messageId'] == c['messageId'] and a['versionId'] == c['versionId'] != b['versionId']
                and not rank and origin == FULL['redo'], key)
        return 'version'
    if not origin:
        require(json.loads(x['visibilityJson']) == {'seeAll':False, 'seeRoles':['user']} and
                WORD in stored(db)[1][2], key)
        return 'scope'
    if rank > 8:
        return 'range'
    if key == 'heavy':
        require(max(estimate(e['content']) for e in entries) == 801 and rank <= 8, key)
        return 'quota'
    return 'window'


def sample(by):
    # Only synthetic, readable fields. The extra attempt correspondence comes from the observer,
    # NOT from the application's persisted inspector summary. No entity IDs travel to the page.
    data = {}
    for key in ('both', 'scope', 'eighth', 'ninth', 'ninth-no-user', 'ninth-no-peer', 'back-last',
                'pad-2311', 'pad-2323', 'pad-2333', 'heavy', 'denied'):
        r = by[key]
        view = r['frames'][-1]['view']
        call = r['calls'][-1]
        h = r['history'][-1][1]
        msgs = call['body']['messages']
        require(call['host'] == 'x.invalid' and not call['body'].get('stream') and msgs[0]['role'] == 'system', key)
        system = msgs[0]['content']
        source = next((s for _, speaker, s in h if speaker == 'N'), '')
        rank = next((i for i, (_, _, s) in enumerate(reversed(h), 1) if WORD in s), None)
        incoming = next((m['content'] for m in msgs[1:] if m['content'] == source), '')
        require(source == incoming, key)
        status = call['status']
        if status == 200:
            require(view['rows'][-1]['id'] == 'S' and view['rows'][-1]['text'] == REPLY, key)
        b = view['panels']['inspection']
        require(call['speaking'] == '阿芜' and r['history'][-1][0] == 'ax', key)
        data[key] = dict(name=call['speaking'], reply=view['rows'][-1]['text'] if status == 200 else '',
                         round=len(r['plans']), status=status, rank=rank, size=len(h), origin=incoming,
                         excerpt=system[system.index(TITLE)+len(TITLE):] if TITLE in system else '',
                         old=OLD in system, listed=any('「改时」· P10' in m[-1] for m in b['modules']),
                         cuts=b['cuts'], tokens=b['tokens'], budget=b['budget'], cause=cause(r, key, rank, incoming))
    require(data['pad-2311']['excerpt'] == '撤回八点。改…' and data['pad-2323']['listed'] and
            not data['pad-2323']['excerpt'] and data['pad-2323']['old'] and not data['heavy']['cuts'] and
            data['back-last']['origin'] == FULL['redo'], 'check specific losses')
    return data


def verify(cases, rows):
    by = {r['id']: r for r in rows}
    require(len(by) == len(rows) == len(cases) == 32, 'matrix')
    totals = Counter()
    for case, row in zip(cases, rows, strict=True):
        marks = audit(case, row)
        totals.update(points=len(row['frames']), panels=sum('panels' in f['view'] for f in row['frames']),
                      turns=len(row['plans']), group=len(row['history']), stream=len(row['calls'])-len(row['history']),
                      refused=sum(c['status'] == 400 for c in row['calls']), stats=len(row['final']['generation_stats']))
        print(case['id'], '/'.join(marks), row['frames'][-1]['view']['panels']['inspection']['tokens'])
    compare(by)
    totals['rejectedEdits'] = challenge({c['id']: c for c in cases}, by)
    print('Observed', dict(totals), flush=True)
    return sample(by)
