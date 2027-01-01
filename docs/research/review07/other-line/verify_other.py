"""Observation checks. A match reproduces an outcome; it does not approve it."""
from collections import Counter
from copy import deepcopy
import json

from check_other import STYLE, TIDE, ETA, BRIEF, WAIT, FARE
from judge import estimate, history, messages, read_panel, require, stored


def settings(c, frames):
    n, tag, old = c['switches'], c['id'], c['old']
    initial = frames[0]
    first = initial['view']
    key = first['key']
    ids = [x[0] for x in first['rows']]
    specs = c['items']
    require(len(ids) == len(set(ids)) == len(specs) and all(ids), (tag, 'module keys'))
    if old:
        require(key == 'edge' and ids == [s['id'] for s in specs], (tag, 'old modules'))
    else:
        require(len(key) == 36 and all(len(i) == 36 for i in ids), (tag, 'settings keys'))
    original = [dict(s, id=k) for k, s in zip(ids, specs, strict=True)]
    offset = 7 if old else len(specs) + sum(not s['enabled'] for s in specs)
    stamps = []
    labels = ['open'] + [f'tap{i}' for i in range(n)] + ['again']
    for i, (f, label) in enumerate(zip(frames, labels, strict=True)):
        taps = min(n, i)
        presets = {p['id']: p.copy() for p in f['db']['prompt_presets']}
        require(f['stage'] == 'settings:' + label and not f['calls'] and
                f['commits'] - initial['commits'] == taps, (tag, label, 'timeline'))
        if c['parent']:
            root = presets.pop('root')
            require(json.loads(root.pop('modulesJson')) == c['parent'] and root == dict(id='root', name='时刻',
                    parentPresetId=None, version=3, presetKind='prompt', paramsJson='{}', modelConfigId=None,
                    createdAt=1, updatedAt=2), (tag, label, 'parent'))
        require(list(presets) == [key], (tag, label, 'one row'))
        row = presets[key]
        touched = deepcopy(original)
        if taps:
            touched = [{k: item[k] for k in ('id', 'content', 'enabled')} for item in original]
            next(x for x in touched if x['content'] == STYLE)['enabled'] = taps == 2
        items = json.loads(row.pop('modulesJson'))
        require(items == touched and f['view'] == dict(key=key, version=offset+taps,
                rows=[[s['id'], s['content'], s['enabled']] for s in touched]), (tag, label, 'persist and read'))
        stamps.append((row.pop('createdAt'), row.pop('updatedAt')))
        kind = 'prompt' if taps else c['kind']
        gen = kind == 'generation'
        require(row == dict(id=key, name='全局模块', parentPresetId='root' if c['parent'] and not taps else None,
                            version=offset+taps, presetKind=kind, modelConfigId='mn' if gen else None,
                            paramsJson='{"temperature":0.5}' if gen else '{}'), (tag, label, 'preset columns'))
    require((not old or stamps[0] == (11, 12)) and stamps[0][0] > 0 and
            all(a == stamps[0][0] and b >= a for a, b in stamps) and stamps == sorted(stamps), (tag, 'stamps'))
    require(all(frames[-1][k] == frames[-2][k] for k in ('db', 'view', 'commits')), (tag, 'cold read'))
    return key, ids


BASE = '群聊场景中，你只以「阿芜」的身份发言，不代言其他角色。回复保持简短自然。'
PERSON = ['你是「阿芜」。\n身份：北渡旅客\n\n暗记N', '你是「阿芜」。\n身份：南市渡工\n\n暗记S']


def route(c, ids, index, visible):
    """Small independent expectation table, not a general interpreter for arbitrary presets."""
    name, explicit, taps = c['family'], c['suffix'], c['switches']
    modules = {s['id']: s['content'] for s in c['items']} | {'p': FARE if name == 'linked' else WAIT}
    labels = {s['id']: k for s, k in zip(c['items'], ids, strict=True)} | {'p': 'p'}
    seq = ''.join(s['id'] for s in c['items'] if s['enabled'] and not (taps == 1 and s['id'] == 'a'))
    history_part = messages(visible)
    prefix = BASE + ('\n\n批注x' if index else '')
    system = [prefix, PERSON[index]]
    hidden = False
    if explicit and not taps and c['old']:
        seq = dict(suffix='a', prefix='a', filtered='a', asleep='a', history='a', counted='at',
                   priority='eat', parent='pat', same='ta', self='a', other='at', cover='at', linked='pae')[name]
        if name in ('suffix', 'prefix', 'filtered') and visible[-1][0] == 'user':
            h = history_part[-1]
            h['content'] = TIDE + '\n' + h['content'] if name == 'prefix' else h['content'] + '\n' + TIDE
        if name == 'linked':
            if not index:
                history_part[-1]['content'] += '\n' + TIDE
        if c['id'].endswith('/only'):
            seq = seq.replace('a', '')
        hidden = name == 'counted'
    return compiled(c, index, modules, labels, seq, system, history_part, hidden)


def cuts_for(c, second):
    # Fixed counts of retained characters BEFORE the ellipsis. 0 is a complete removal.
    # No implementation of the app's floating-point allocation or ordering policy.
    name = c['family']
    point, off = c['suffix'], c['switches'] == 1
    if name in ('grow', 'shrink', 'move'):
        if not second:
            return {}
        if not point:
            if name == 'grow':
                return {} if off else {'all': 11}
            return {'all': 9 if off else 12}
        if name == 'grow':
            return {} if off else {'a': 3}
        if off:
            return {'e': 0, 'v': 5}
        return {'e': 0, 'v': 1} if name == 'shrink' else {'a': 0, 'e': 0, 'v': 5}
    if len(c['question']) == 6:
        return {}
    i = len(c['question']) - 2330
    if name.startswith('gain'):
        if not second or off:
            return {}
        return {'a': [10, 7, 3, 0][i]} if point else {'all': [17, 15, 13, 11][i]}
    if not second:
        if off or not i:
            return {}
        if point:
            return {'e': [None, 6, 3, 0][i]}
        out = {'all': [None, 33, 31, 29][i]}
        if i >= 2:
            out['who'] = len(PERSON[0]) - 2
        return out
    if point:
        return {'e': 0, 'm': (8-i if off else [3, 3, 1, 1][i])}
    return {'all': ([12, 11, 9, 8] if off else [16, 14, 12, 10])[i]}


def compiled(c, index, modules, labels, seq, system, hist, hidden):
    def detail(k, t, p, s):
        return (s, dict(type=k, title=t, priority=p, tokens=estimate(s), truncated=False, details=[]))
    parts = {'base': detail('system', '基础设定', 100, system[0]),
             'who': detail('character', '角色卡：阿芜', 90, system[1])}
    if not c['suffix']:
        if seq:
            parts['all'] = detail('custom', '用户附加指令', 80, '\n'.join(modules[k] for k in seq))
    else:
        priority = c['family'] == 'priority' and not c['switches']
        for k in seq:
            p = {'t': 10, 'e': 110}.get(k, 60) if priority else 60
            what = '头部' if p == 10 else '尾部'
            kind = 'history' if k == 't' and hidden else 'custom'
            parts[k] = detail(kind, f'预设（{what}）:' + labels[k], p, modules[k])
    cuts = []
    for k, length in cuts_for(c, index).items():
        text, m = parts[k]
        require(0 <= length < len(text), (c['id'], k, length))
        title = m['title']
        if length:
            cuts.append(f'截断模块[{title}]')
            parts[k] = text[:length] + '…', dict(m, tokens=estimate(text[:length]), truncated=True)
        else:
            cuts.append(f'移除模块[{title}]（{m["tokens"]} tok）')
            del parts[k]
    ordered = sorted(parts.values(), key=lambda p: -p[1]['priority'])
    system_text = '\n\n'.join(t for t, m in ordered if m['type'] != 'history')
    return [dict(role='system', content=system_text)] + hist, [m for _, m in ordered], cuts


def audit(c, r):
    tag = c['id']
    require(tag == r['id'] and not r['initial'] and len(r['calls']) == len(r['history']) == len(r['pairs']) == 2, tag)
    frames = r['frames']
    key, ids = settings(c, frames[:-4])
    dialog, entry, first, cold = frames[-4:]
    require([f['stage'] for f in frames[-4:]] == ['dialog', 'entry', 'first', 'cold'] and
            [f['calls'] for f in frames[-4:]] == [0, 0, 2, 2], tag)
    for db in [f['db'] for f in frames[-4:]] + [rec['seen'] for rec in r['calls']]:
        require(db['prompt_presets'] == frames[-5]['db']['prompt_presets'], (tag, 'stable during use'))
        if db is not dialog['db']:
            conv, = db['conversations']
            require(conv['promptPresetId'] == (key if c['suffix'] else None), (tag, 'reference'))
    seq, builds, stats, observed = [], [], [], []
    read_panel(entry, builds, stats, seq, tag)
    seq.append(('USER', None, c['question'], None, False))
    for i, site in enumerate('nx'):
        agent = 'ax' if i else 'char:N'
        call = r['calls'][i]
        visible = history(seq)
        if i and c['scope'] == 'user':
            visible = visible[:1]
        require(r['history'][i] == [agent, visible] and stored(call['seen']) == seq, (tag, 'history'))
        body = call['body']
        require((call['host'], body['model'], call['status']) == (site + '.invalid', site, 200)
                and not body.get('stream'), (tag, 'route'))
        msgs = body['messages']
        wanted, listed, cuts = route(c, ids, i, visible)
        require(msgs == wanted, (tag, i, 'wrong wire', msgs[0], wanted[0]))
        probes = [[[m['role'], m['content']] for m in route(dict(c, suffix=ref), ids, i, visible)[0]]
                  for ref in (False, True)]
        require(r['pairs'][i] == [key, agent, probes], (tag, i, 'both reads on the same row'))
        b, = [b for b in call['seen']['prompt_builds'] if b['agentId'] == agent]
        builds.append(b)
        summary, = json.loads(b['finalMessagesJson'])
        require(b['budgetTokens'] == 2400 and b['totalTokens'] == sum(estimate(m['content']) for m in msgs)
                and set(summary) == {'redacted', 'count', 'roles', 'totalChars', 'note'}
                and summary['redacted'] is True and summary['totalChars'] == sum(len(m['content']) for m in msgs)
                and summary['roles'] == Counter(m['role'] for m in msgs) and summary['count'] == len(msgs), (tag, 'summary'))
        require(json.loads(b['modulesJson']) == listed and json.loads(b['truncationsJson']) == cuts,
                (tag, i, 'listed vs sent', b['modulesJson'], listed, b['truncationsJson'], cuts))
        answer = '我来带路。' if i else c['line']
        require(call['answer'] == answer and TIDE not in answer, (tag, 'no echo'))
        stats.append((site, len(seq), estimate(answer)))
        seq.append(('CHARACTER', 'S' if i else 'N', answer, site, False))
        observed.append(dict(messages=msgs, budget=b['totalTokens']))
    for f in (first, cold):
        require(stored(f['db']) == seq and not f['view']['error'], (tag, 'cold conversation'))
        read_panel(f, builds, stats, seq, tag)
    return observed


def challenge(opts, rows):
    def preset(r, **changes):
        for f in r['frames'][1:-4]:
            row = next(x for x in f['db']['prompt_presets'] if x['name'] == '全局模块')
            row.update(changes)

    def change(r, index, before, after):
        m = r['calls'][index]['body']['messages'][0]
        require(before in m['content'], 'bad mutation')
        m['content'] = m['content'].replace(before, after)

    examples = [
        ('plain/auto/back', lambda r: r['frames'][1]['view']['rows'].reverse()),
        ('twins/point/off', lambda r: r['frames'][2]['view']['rows'].pop()),
        ('suffix/point/back', lambda r: r['frames'][2]['view']['rows'][-1].__setitem__(2, True)),
        ('parent/auto/off', lambda r: preset(r, parentPresetId='root')),
        ('linked/point/off', lambda r: preset(r, presetKind='generation')),
        ('other/point/off', lambda r: preset(r, modulesJson='[]')),
        ('same/point/keep', lambda r: r['frames'][-1]['db']['conversations'][0].update(promptPresetId=None)),
        ('cover/point/only', lambda r: r['frames'][1].update(commits=0)),
        ('prefix/point/keep', lambda r: r['calls'][0]['body']['messages'][1].update(role='system')),
        ('filtered/auto/off', lambda r: r['history'][1][1].append(['assistant', 'N', TIDE])),
        ('grow/auto/off', lambda r: change(r, 1, BRIEF, '不报时。')),
        ('shrink/auto/off', lambda r: change(r, 1, '09:3…', '09:30')),
        ('priority/point/keep', lambda r: change(r, 1, ETA, 'ETA: 09:31')),
        ('counted/point/keep', lambda r: r['frames'][-1]['view']['panels']['inspection']['modules'].pop()),
        ('suffix/point/keep', lambda r: r['pairs'][1][2].reverse()),
        ('history/auto/back', lambda r: r['calls'][1].update(host='n.invalid')),
        ('asleep/auto/off', lambda r: r['calls'][0].update(answer=TIDE)),
        ('self/point/only', lambda r: r['calls'][0]['seen']['prompt_builds'][0].update(totalTokens=1)),
    ]
    for k, fn in examples:
        broken = deepcopy(rows[k])
        fn(broken)
        try:
            audit(opts[k], broken)
        except ValueError:
            continue
        raise ValueError('accepted altered evidence: ' + k)
    print('rejected', len(examples))


def verify(cases, records):
    opts, rows = ({t['id']: t for t in group} for group in (cases, records))
    require(rows.keys() == opts.keys() and len(rows) == len(cases) == len(records), 'coverage')
    data = {k: audit(c, rows[k]) for k, c in opts.items()}
    print('cases', len(rows), 'frames', sum(len(r['frames']) for r in records),
          'intercepts', len(rows)*2, 'paired reads', len(rows)*2)
    for f in dict.fromkeys(c['family'] for c in cases):
        family = [k for k, c in opts.items() if c['family'] == f]
        require(all(rows[k]['history'] == rows[family[0]]['history'] for k in family), (f, 'different history'))
        for k in family:
            other = k.replace('/point/', '/auto/') if '/point/' in k else k.replace('/auto/', '/point/')
            for j in (0, 1):
                partner = rows[other]['pairs'][j][2][int(opts[k]['suffix'])]
                require(data[k][j]['messages'] == [dict(role=a, content=b) for a, b in partner], (k, 'partner'))
        effects = []
        for ref in ('auto','point'):
            def sample(action):
                return data[f + '/' + ref + '/' + action]
            def editor(action):
                return rows[f + '/' + ref + '/' + action]['frames'][-5]['view']['rows']
            back = sample('back') == sample('keep')
            only = sample('only') == sample('off') if opts[family[0]]['old'] else None
            effects.append(('=' if back else '!') + ('-' if only is None else ('=' if only else '!')))
            if ref == 'auto' or not opts[family[0]]['old']:
                require(back and only is not False, (f, ref, 'round trip'))
            if only is not None:
                require(editor('keep') == editor('back') and editor('off') == editor('only'), (f, ref, 'row equality'))
                for j in (0, 1):
                    same = lambda a, b: sample(a)[j]['messages'] == sample(b)[j]['messages']
                    require(same('keep', 'back') == (ref == 'auto' or f == 'asleep') and
                            same('off', 'only') == (ref == 'auto' or f in ('same', 'asleep')), (f, ref, j))
        print(f, *effects, ' '.join('/'.join(str(v['budget']) for v in data[k]) for k in family))
    over = sum(r['budget'] > 2400 for pair in data.values() for r in pair)
    require(over == 44, ('budget observations', over))
    print('over local estimate', over)
    challenge(opts, rows)
    return samples(data)


def samples(data):
    # Deliberately bounded to the phrases used here. Counts and text positions depend on this fixture.
    out = {}
    for key, family, ref, target, label, explanation in [
        ('grow', 'grow', 'auto', BRIEF, BRIEF, '原先截在前一句里'),
        ('shrink', 'shrink', 'auto', ETA, ETA, '关的是末句，裁口却往前移'),
        ('move', 'move', 'auto', ETA, ETA, '一行要求放在最前面'),
        ('stable', 'gain6', 'auto', TIDE, TIDE, '短问，两人原本都带这句'),
        ('suffix', 'suffix', 'point', TIDE, TIDE, '后缀改成系统段'),
        ('filtered', 'filtered', 'point', TIDE, TIDE, '南市只听提问，原来也带'),
        ('parent', 'parent', 'point', WAIT, WAIT, '父项断开'),
        ('other', 'other', 'point', WAIT, WAIT, '旁句不再盖住它'),
        ('self', 'self', 'point', TIDE, TIDE, '原来自己盖住自己'),
        ('priority', 'priority', 'point', ETA, ETA, '从最前移到角色之后'),
    ]:
        def location(record):
            sys, user, *rest = record['messages']
            require(all(target not in x['content'] for x in rest), 'echo')
            if target in user['content']:
                return '问后'
            if target == ETA and 'ETA: 09:3…' in sys['content']:
                return '角色后·09:3…'
            if target not in sys['content']:
                return '无'
            return '最前' if sys['content'].startswith(target) else '角色后'
        series = [data[f'{family}/{ref}/{a}'] for a in ('keep', 'off', 'back')]
        if key in ('grow', 'shrink', 'move'):
            require(all(r['budget'] <= 2400 for pair in series for r in pair), key)
        out[key] = dict(label=label, why=explanation, legacy=ref == 'point',
                        seats=[[location(pair[i]) for pair in series] for i in range(2)])
    return out
