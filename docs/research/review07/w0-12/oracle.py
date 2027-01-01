"""Independent W0-12 cases and verdicts. No production constants or exception strings."""

from collections import Counter


ADAPTER = {'openai_compat': 'OpenAiCompatProvider', 'anthropic': 'AnthropicProvider',
           'gemini': 'GeminiProvider', 'codex': 'CodexResponsesProvider'}
# profile: (extra X, extra Y or absent, gap after call, first 200 or none, uninterrupted route)
PLANS = {'zero': (0, -1, 0, 0, 'X'), 'one': (1, -1, 1, 2, 'XX'),
         'fail': (1, -1, 1, 0, 'XX'), 'two': (2, -1, 2, 3, 'XXX'),
         'remaining': (2, -1, 1, 3, 'XXX'),
         'chain': (1, 0, 1, 3, 'XXY'), 'handoff': (0, 0, 1, 2, 'XY'),
         'reserve': (0, 1, 2, 3, 'XYY')}


def vectors():
    return [dict(id=f'{p}/{lane}/{name}/{int(stop)}', protocol=p, lane=lane, name=name,
                 x=x, y=y, after=k, success=ok, handoff=name == 'handoff', stop=stop)
            for p in ADAPTER for lane in ('plain', 'bound', 'tool') for name, (x, y, k, ok, _) in PLANS.items()
            if y == -1 or lane == 'plain' for stop in ([False, True] if k else [False])]


def call(n, host, status):
    return [f'new:{n}:{host}', f'start:{n}', f'hit:{n}:{status}', f'end:{n}']


def prefix(c):
    route = PLANS[c['name']][-1]
    k = c['after']
    proof = ['send', 'stored']
    for i in range(k):
        proof += call(i + 1, route[i], 503)
    if k:
        if c['handoff']:
            proof += ['lookup:Y', 'gap:handoff']
        else:
            method = 'withRetry' if c['lane'] == 'bound' else 'streamWithControl'
            proof += [f"gap:{ADAPTER[c['protocol']]}:{method}"]
        proof += ['busy'] + (['stop', 'returned'] if c['stop'] else ['continue'])
        if c['handoff']:
            proof += ['resume:Y']
    return proof


def suffix(n):
    return ['joined', 'explicit', 'accepted'] + call(n, 'X', 200) + ['done']


def fresh_ok(row):
    events = row['events']
    if events.count('joined') != 1:
        return False
    cut = events.index('joined')
    created = sum(e.startswith('new:') for e in events[:cut])
    return events[cut:] == suffix(created + 1) and row['fresh'] == row['answered'] == 1


def verdict(c, row):
    proof = prefix(c)
    events = row['events']
    if events[:len(proof)] != proof or events.count('joined') != 1:
        return 'UNKNOWN'  # Includes creation racing with stop. Never pass on absence alone.
    cut = events.index('joined')
    old = events[:cut]
    post = events[len(proof):cut]
    hits = sum(e.startswith('hit:') for e in old)
    tool = c['lane'] == 'tool'
    if not row['question'] or row['tools'] != (hits if tool else 0) or len(row['runs']) != int(tool):
        return 'UNKNOWN'
    if c['stop']:
        if any(e.startswith('hit:') for e in post):
            return 'REENTERED'
        if any(e.startswith('start:') for e in post):
            return 'STARTED'
        if any(e.startswith('new:') for e in post):
            return 'CREATED_ONLY'
        if post:
            return 'UNKNOWN'
        if row['old'] or row['partial'] or row['carry'] or (tool and row['runs'] != ['cancelled']):
            return 'STATE'
    else:
        route = PLANS[c['name']][-1]
        expected = []
        for i in range(c['after'], len(route)):
            expected += call(i + 1, route[i], 200 if i + 1 == c['success'] else 503)
        status = 'success' if c['success'] else 'failed'
        if (post != expected or row['old'] != int(bool(c['success'])) or row['partial']
                or (tool and row['runs'] != [status])):
            return 'UNKNOWN'  # Control no longer exercises the specified branch.
    if not fresh_ok(row):
        return 'FRESH'
    if row['oldStored'] != 1 or row['toolSteps']:
        return 'STATE'
    return 'PASS'


def evaluate(cases, rows):
    if [r['id'] for r in rows] != [c['id'] for c in cases] or cases != vectors():
        raise ValueError('missing, duplicated or reordered cases')
    results = [(c, r, verdict(c, r)) for c, r in zip(cases, rows)]
    for name in PLANS:
        for lane in ('plain', 'bound', 'tool'):
            group = [(c, r, v) for c, r, v in results if c['name'] == name and c['lane'] == lane]
            if not group:
                continue
            control = Counter(v for c, r, v in group if not c['stop'])
            stopped = Counter(v for c, r, v in group if c['stop'])
            print(name, lane, 'control', dict(control), 'stop', dict(stopped))
    for c, r, v in results:
        if v in ('UNKNOWN', 'FRESH', 'STATE'):
            print(c['id'], v, *r['events'])
    stops = [r for c, r, v in results if c['stop'] and v != 'UNKNOWN']
    posts = [r['events'][r['events'].index('returned') + 1:r['events'].index('joined')] for r in stops]
    print('all', dict(Counter(v for _, _, v in results)))
    print('after returned, before joined:',
          {kind: sum(e.startswith(kind + ':') for post in posts for e in post) for kind in ('new', 'start', 'hit')})
    print('hits per confirmed stop:', dict(Counter(sum(e.startswith('hit:') for e in post) for post in posts)))
    print('confirmed stop rows', len(stops), 'sums',
          {k: sum(r[k] for r in stops) for k in ('old', 'partial', 'carry', 'stats', 'fresh', 'answered')})
    print('all rows: fresh ok', sum(map(fresh_ok, rows)), 'same body per host', sum(r['same'] for r in rows),
          'first stored once', sum(r['oldStored'] == 1 for r in rows), 'tool steps', sum(r['toolSteps'] for r in rows))
    return all(v == 'PASS' for _, _, v in results)


def self_test():
    cases = vectors()
    if len({c['id'] for c in cases}) != 132 or len(cases) != 132:
        raise ValueError('matrix incomplete')
    c = next(x for x in cases if x['id'] == 'openai_compat/plain/one/1')
    p = ['send', 'stored', 'new:1:X', 'start:1', 'hit:1:503', 'end:1',
         'gap:OpenAiCompatProvider:streamWithControl', 'busy', 'stop', 'returned']
    row = dict(question=True, tools=0, runs=[], old=0, partial=0, carry=0, fresh=1, answered=1,
               oldStored=1, toolSteps=0)
    for trace, want in [
        (p + suffix(2), 'PASS'), (p[:-1] + suffix(2), 'UNKNOWN'),
        (p[:5] + p[6:] + suffix(2), 'UNKNOWN'), (p[:-4] + ['miss'] + suffix(2), 'UNKNOWN'),
        (p[:-1] + ['new:2:X', 'returned'] + suffix(3), 'UNKNOWN'),
        (p + ['new:2:X'] + suffix(3), 'CREATED_ONLY'),
        (p + ['new:2:X', 'start:2'] + suffix(3), 'STARTED'),
        (p + call(2, 'X', 503) + suffix(3), 'REENTERED'),
        (p + call(2, 'Y', 200) + suffix(3), 'REENTERED'),
        (p + ['joined', 'explicit', 'done'], 'FRESH'),
    ]:
        if verdict(c, dict(row, events=trace)) != want:
            raise ValueError(f'bad verdict for {trace}')
    for case in cases:
        route = PLANS[case['name']][-1]
        size = case['after'] if case['stop'] else len(route)
        success = bool(case['success']) and not case['stop']
        tool = case['lane'] == 'tool'
        state = 'cancelled' if case['stop'] else 'success' if success else 'failed'
        trace = prefix(case)
        for i in range(case['after'], size):
            trace += call(i + 1, route[i], 200 if i + 1 == case['success'] else 503)
        green = dict(row, events=trace + suffix(size + 1), old=int(success), tools=size if tool else 0,
                     runs=[state] if tool else [])
        if verdict(case, green) != 'PASS' or verdict(case, dict(green, answered=0)) == 'PASS':
            raise ValueError(f"gate unable to distinguish recovery for {case['id']}")
