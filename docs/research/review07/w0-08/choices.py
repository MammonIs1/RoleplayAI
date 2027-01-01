"""Synthetic choices. Intended destinations and assertions are independent of observations."""

from collections import Counter
import json

from oracle import require


def seed():
    return dict(tool_services=[dict(id=s, kind='search', name='同名', baseUrl=f'https://192.0.2.{i}',
                                    apiKeyEnc=None, authMode='none', maxResults=5, timeoutMs=15000,
                                    requestTemplateJson='{"method":"GET","path":"/search","queryTemplate":"?q={query}"}',
                                    responseParseJson='{"resultsPath":"$.results"}',
                                    enabled=1, sortOrder=0, createdAt=i, updatedAt=i)
                               for i, s in enumerate('AB', 1)],
                app_defaults=[dict(id='default', generationParamsJson='{}', defaultSearchServiceId='B',
                                   toolPolicyJson='{}', updatedAt=1)])


def vectors():
    out = []

    def add(entry, mode, point='-', permitted='B'):
        name = f'{entry}-{mode}' if point == '-' else f'{entry}-{point}-{mode}'
        c = dict(id=name, entry=entry, mode=mode, point=point,
                 initial={} if mode == 'none' else seed(), permitted=permitted)
        if mode == 'delete':
            c.update(action='delete', late=False, fault=None,
                     competing=[['DELETE FROM tool_services WHERE id=?', ['B']]])
        out.append(c)

    add('manual', 'first', permitted='A')
    add('manual', 'none', permitted='')
    add('manual', 'tap', 'read')
    for entry in ('manual', 'test', 'agent'):
        for mode in ('steady', 'fail', 'empty', 'invalid'):
            add(entry, mode)
        for mode in ('move', 'path', 'off', 'delete'):
            add(entry, mode, 'picked', '')
        add(entry, 'off', 'built', '')
        add(entry, 'cancel', 'built', '')
        add(entry, 'cancel', 'read')
    add('agent', 'deny', permitted='')
    add('agent', 'none', permitted='')
    add('agent', 'failAll')
    add('agent', 'switch', 'available', '')
    add('agent', 'bothOff', 'available', '')
    add('agent', 'renameSwitch', 'read')
    return out


def parts(events, key):
    return [e.split(':', 1)[1] for e in events if e.startswith(key + ':')]


def normalize(case, row):
    name, mode, point = case['id'], case['mode'], case['point']
    require(row['id'] == name and row['initial'] == case['initial'], name + ' seed')
    services = {s['id']: s for s in row['final'].get('tool_services', [])}
    require(all(s['apiKeyEnc'] is None for s in services.values()), name + ' key')
    b = services.get('B')
    require((b is None) == (mode in ('none', 'delete')), name + ' presence')
    if b:
        require(b['baseUrl'] == ('https://192.0.2.3' if mode == 'move' else 'https://192.0.2.2'), name + ' target')
        require(json.loads(b['requestTemplateJson'])['path'] == ('/new' if mode == 'path' else '/search'),
                name + ' path')
        require(b['enabled'] == int(mode not in ('off', 'bothOff')), name + ' enabled')
        require(services['A']['enabled'] == int(mode != 'bothOff'), name + ' other')
        require(services['A']['name'] == ('北站' if mode == 'renameSwitch' else '同名'), name + ' name')
        pref = row['final']['app_defaults'][0]['defaultSearchServiceId']
        require(pref == ('A' if mode in ('switch', 'renameSwitch') else 'B'), name + ' preference')
    if mode == 'delete':
        require(set(services) == {'A'} and row['final']['app_defaults'][0]['defaultSearchServiceId'] == 'B',
                name + ' deleted service, stale preference')

    obs = row['readback']
    events = obs['events']
    require(parts(events, 'change') == ([] if point == '-' else [point + ':' + mode]), name + ' window')
    require(parts(events, 'list') == ([''] if mode == 'none' else ['AB']), name + ' list')
    if case['entry'] == 'manual':
        picked = {'first': 'A', 'none': '-'}.get(mode, 'B')
        require(parts(events, 'selected') == [picked], name + ' manual choice')
    if point != '-':
        before = events[:events.index('change:' + point + ':' + mode)]
        marker = dict(picked='default' if case['entry'] == 'agent' else 'selected',
                      available='resolve', built='build', read='read')[point]
        require(parts(before, marker) == ['B'], name + ' before')
        if point != 'read':
            require(not parts(before, 'take') and not parts(before, 'builtin'), name + ' early handoff')
    writes = [e[2] for e in row['trace'] if e[:2] == ['insert', 'tool_runs']]
    require(not any(e[0] == 'rollback' for e in row['trace']), name + ' rollback')
    runs = row['final'].get('tool_runs', [])
    require([[r[k] for k in ('serviceId', 'status', 'conversationId')] for r in runs] == obs['runs'],
            name + ' reopen')
    if writes:
        require(runs == [writes[-1]] and len({r['id'] for r in writes}) == 1, name + ' run')
        q = '测试测试' if case['entry'] == 'test' else '灯塔 + 周五'
        require(all(json.loads(r['argsJson']) == {'query': q} for r in writes), name + ' query')
    return dict(id=name, events=events, runs=obs['runs'],
                states=[r['status'] for r in writes],
                earlyEnd=any(r['finishedAt'] is not None and r['status'] == 'running' for r in writes))


def route(events):
    return [s.split(':')[1] for s in events if s.startswith(('take:', 'builtin:'))]


def issues(c, record):
    """Check the scope of one intent, not the number of providers in a registry."""
    e, entry, mode = record['events'], c['entry'], c['mode']
    allowed = [c['permitted']] if c['permitted'] else []
    reasons = []
    if route(e) != allowed:
        reasons.append('handoff')
    received = parts(e, 'take')
    if parts(e, 'read') != received or parts(e, 'close') != received or e.count('call') != len(received):
        reasons.append('call')
    if (received and parts(e, 'build') != received) or (not allowed and 'call' in e):
        reasons.append('launch')
    output = [x for x in e if x.startswith(('staged:', 'test:', 'notice:', 'answer:'))]
    text = '\n'.join(output)
    if mode in ('cancel', 'tap'):
        if ('cancelled' not in e or output or e.count('callCancelled') != int(c['point'] == 'read')):
            reasons.append('stop')
        status = 'cancelled'
    elif not allowed:
        if not ('disabled' in e or text.startswith(('test:连接失败', 'answer:true:', 'notice:'))):
            reasons.append('hold')
        status = None
    elif mode in ('fail', 'failAll', 'invalid'):
        if not text.startswith(('test:连接失败', 'answer:true:', 'notice:')) or '没有返回结果' in text:
            reasons.append('failure')
        status = 'failed'
    elif mode == 'empty':
        if not any(fragment in text for fragment in ('没有返回结果', '0 条结果', '未找到相关结果')):
            reasons.append('empty')
        status = 'success'
    else:
        if len(output) != 1 or '本地' + allowed[0] not in text:
            reasons.append('result')
        if entry == 'agent' and text and 'via 同名' not in text:
            reasons.append('label')
        status = 'success'
    if entry != 'agent' and status:
        expected = ['pending', 'running', status]
        destination = 'A' if mode == 'first' else 'B'
        if (record['states'] != expected or
                record['runs'] != [[destination, status, 'here' if entry == 'manual' else None]]):
            reasons.append('record')
    return reasons


def self_test():
    cases = vectors()
    require(len({c['id'] for c in cases}) == len(cases), 'duplicate case')
    sample = dict(entry='agent', mode='steady', permitted='B')
    good = ['build:B', 'call', 'take:B', 'read:B', 'close:B', 'answer:false:本地B via 同名']
    for events, problem in [(good, None), (good[:-2] + good[-1:], 'call'),
                            (good + ['builtin:I'], 'handoff'), (good[:-1] + ['answer:false:本地B via 北站'], 'label'),
                            (good[:-1], 'result')]:
        require(issues(sample, dict(events=events)) == ([] if not problem else [problem]), 'self-test')
    stopped = dict(sample, mode='cancel', point='built', permitted='')
    require(not issues(stopped, dict(events=['build:B', 'cancelled'])), 'unlaunched')
    require('stop' in issues(stopped, dict(events=good)), 'stop')
    require(route(['builtin:I']) == ['I'] and route(good + ['builtin:I']) == ['B', 'I'], 'distinct legs')
    for entry in ('manual', 'test'):
        control = dict(sample, entry=entry)
        reply = 'staged:本地B' if entry == 'manual' else 'test:连接成功 本地B'
        record = dict(events=good[:-1] + [reply], states=['pending', 'running', 'success'],
                      runs=[['B', 'success', 'here' if entry == 'manual' else None]])
        require(not issues(control, record) and issues(control, dict(record, runs=[])) == ['record'], entry)


def evaluate(cases, rows, verbose):
    require(len(cases) == len(rows), 'incomplete collection')
    counts, reasons, terminals = Counter(), Counter(), Counter()
    for case, row in zip(cases, rows):
        record = normalize(case, row)
        events = record['events']
        failed = issues(case, record)
        reasons.update(failed)
        counts['fail' if failed else 'pass'] += 1
        for key in ('build', 'take', 'close', 'builtin'):
            counts[key] += len(parts(events, key))
        counts['cancelCall'] += events.count('callCancelled')
        counts['runs'] += len(record['runs'])
        counts['runningAlreadyEnded'] += record['earlyEnd']
        counts['allAxisPass'] += not failed and not record['earlyEnd']
        terminals.update(r[1] for r in record['runs'])
        if verbose:
            print(json.dumps(dict(record, issues=failed), sort_keys=True, ensure_ascii=False))
        elif failed:
            print(case['id'], ','.join(failed))
    print('scope', dict(counts))
    print('nonexclusive', dict(reasons))
    print('manual/test records', dict(terminals))
    return not counts['fail'] and not counts['runningAlreadyEnded']
