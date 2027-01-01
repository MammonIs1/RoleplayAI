"""Independent, revision-specific expected orders. Reproducing them is not shipping acceptance."""
from collections import Counter
from copy import deepcopy
import json

from oracle import require
from verify_voice import joined

ASK = '下一班船呢？'
TAIL = '只报潮时。'
NAMES = dict(N='阿芜', S='阿芜', L='雪照')
PART = dict(N='北渡旅客', S='南市渡工', L='守灯人')

# One group per explicit action. Uppercase = intended character, lowercase = executor,
# * = director, - = no attempt. Do not derive the order from app sorting or plan output.
ROUTES = {
    'fixed': ('NS', 'ns'), 'swap': ('SN', 'sn'), 'clear': ('NL', 'nl'),
    'no-model': ('NS', 'n'), 'blank': ('NS', 'ns'), 'end': ('NS', 'ns'),
    'repeat': ('NS NS', 'ns ns'), 'open-again': ('NS NS', 'ns ns'),
    'first-refused': ('NS NS', 'n ns'), 'start-over': ('NS NS', 'ns ns'),
    'rename': ('NL', 'nl'), 'switch': ('NS NS', 'ns nx'),
    'same-first-n': ('NSL', 'nsl'), 'same-first-s': ('SNL', 'snl'),
    'rotate-GROUP': ('SLN LNS', 'sl lns'), 'rotate-ARENA': ('SL LN', 'sl ln'),
    'rotate-two': ('SN NS', 'sn ns'), 'fixed-linked': ('SN', 'sx'),
    'old-first': ('NS', 'nx'), 'new-first': ('NS', 'ny'), 'old-missing': ('NS', 'n'),
    'named-NS': ('N', '*n'), 'named-SN': ('S', '*s'), 'named-clear': ('L', '*l'),
    'named-old': ('S', '*x'), 'named-card': ('N', '*n'), 'named-shadow': ('N', '*x'),
    'named-no-model': ('N', '*n'), 'named-fail': ('-', '*'), 'named-again': ('L N', '*l *n'),
    **{'heard-' + k: ('NS NS', 'nx nx') for k in ('all', 'user', 'character', 'unspecified')},
}


def candidates(c, round_no):
    result = {i: ['char:' + i, i, NAMES[i]] for i in c['cast']}
    link = c['link']
    if link == 'reverse':
        result['S'] = ['ay', 'S', '水手']
    elif link == 'shadow':
        result['N'] = ['ax', 'N', '雪照']
    elif link or (c['change'] == 'relink' and round_no == 1):
        i = 'N' if link == 'N' else 'S'
        result[i] = ['ax', i, '引航员']
    return result


def inspect(c, row):
    key = c['id']
    plans, paths = (s.split() for s in ROUTES[key])
    calls = row['calls']
    frames = {f['stage']: f for f in row['frames']}
    order = ['dialog', 'entry', 'first'] + (['returned'] if c['follow'] == 'public' else []) + ['settled', 'again']
    require(key == row['id'] and not row['initial'] and list(frames) == order and len(frames) == len(order) and
            len(calls) == sum(map(len, paths)) and len(plans) == 1 + bool(c['follow']), key)
    view = {k: f['view'] for k, f in frames.items()}
    final = row['final']
    conv, = final['conversations']
    model = ('m' + c['model']) if c['model'] else ''
    require(view['dialog'] == dict(choices=[[i, NAMES[i]] for i in 'LSN'], selected=list(c['cast']),
            mode=c['mode'], policy=c['policy']) and conv['mode'] == c['mode'] and
            conv['orchestratorPolicy'] == c['policy'] and json.loads(conv['characterIdsJson']) == list(c['cast']) and
            (conv['modelConfigId'] or '') == model and conv['title'] == '夜航', key)
    require(final == frames['again']['db'] == frames['settled']['db'] and
            not final.get('agent_runs') and not final.get('run_steps'), key)
    rows = joined(final)
    pins = sorted(final['branch_messages'], key=lambda p: p['position'])
    expected = [('USER', None, ASK, None)]
    stats, builds, history = [], [], []
    n = 0
    picks = []
    for i, (plan, path, captured) in enumerate(zip(plans, paths, row['plans'], strict=True)):
        agents = candidates(c, i)
        plan = plan.replace('-', '')
        require(captured == dict(cast=list(c['cast']), candidates=list(agents.values()),
                                turns=[agents[a][0] for a in plan]), (key, captured))
        for j, step in enumerate(path):
            call = calls[n]
            n += 1
            director = step == '*'
            site = (c['model'] or 'n') if director else step
            failed = c['fail'] == n
            blank = c['blank'] == n
            body = call['body']
            msgs = body['messages']
            require(call['host'] == site + '.invalid' and body['model'] == site and not body.get('stream') and
                    call['status'] == (400 if failed else 200) and bool(call['answer']) != blank, (key, n))
            require(joined(call['seen']) == rows[:len(expected)] and [r[:4] for r in rows[:len(expected)]] == expected,
                    (key, n, 'what was committed at interception'))
            if director:
                require(c['policy'] == 'director' and j == 0 and not call['speaking'] and body['max_tokens'] == 16, key)
                names = '\n'.join(a[2] for a in agents.values())
                require(msgs == [dict(role='system', content='你是导演。根据对话历史，从候选中选出下一个最该发言的角色，只输出名字。'),
                                 dict(role='user', content=f'候选：\n{names}\n\n历史：\n{ASK}')], key)
                if not failed:
                    picks.append(call['answer'])
                continue
            who = plan[j - int(path.startswith('*'))]
            agent = agents[who][0]
            builds.append(agent)
            prompt = msgs[0]['content']
            require(call['speaking'] == NAMES[who] and msgs[0]['role'] == 'system' and
                    f'你只以「{NAMES[who]}」的身份发言' in prompt and
                    [k for k in PART if PART[k] in prompt] == [who] == [k for k in PART if '暗记' + k in prompt] and
                    [k for k in 'xy' if '批注' + k in prompt] == ([site] if site in 'xy' else []) and
                    body['temperature'] == dict(N=.2, S=.3, L=.4)[who], (key, n, 'prompt'))
            visible = [['user', '', ASK]] + [['assistant', r[1], r[2]] for r in expected[1:]]
            if who == 'S' and c['scope'] in ('user', 'character'):
                visible = visible[:1] if c['scope'] == 'user' else []
            history.append([agent, visible])
            outward = [dict(role=role, content=words) for role, _, words in visible]
            if c['suffix'] and len(visible) == 1:
                outward[0]['content'] += '\n' + TAIL
            require(msgs[1:] == outward, (key, n, 'wire history', msgs[1:]))
            if not blank:
                stats.append((site, None if failed else pins[len(expected)]['messageId'], failed))
            if not failed and not blank:
                expected.append(('CHARACTER', who, call['answer'], site))
        if i == 0:
            first = len(expected)
    require([r[:4] for r in rows] == expected and not any(r[-1] for r in rows) and history == row['history'] and
            picks == c['pick'] and Counter(b['agentId'] for b in final.get('prompt_builds', [])) == Counter(builds), key)
    actual = final.get('generation_stats', [])
    require(Counter(stats) == Counter((r['model'], r['messageId'], bool(r['errorCategory'])) for r in actual) and
            all(r['providerId'] == 'p' + r['model'] and r['modelConfigId'] == 'm' + r['model'] and
                r['conversationId'] == conv['id'] for r in actual), (key, 'stats'))
    for stage in order[1:]:
        f = frames[stage]
        v = f['view']
        size = 0 if stage == 'entry' else first if stage in ('first', 'returned') else len(rows)
        num = 0 if not size else len(paths[0]) if stage in ('first', 'returned') else n
        error = bool(c['fail'] and key != 'named-fail' and (stage == 'first' or (stage == 'settled' and not c['follow'])))
        require(f['calls'] == num and v['mode'] == c['mode'] and v['cast'] == list(c['cast']) and v['model'] == model and
                bool(v['error']) == error == v['retry'] and joined(f['db']) == rows[:size], (key, stage))
        count = len(f['db'].get('generation_stats', []))
        require(v['stats'].startswith(f'本会话 {count} 轮 · ') if count else not v['stats'], (key, 'caption'))
        for m, (kind, who, words, _, version, partial) in zip(v['rows'], rows[:size], strict=True):
            label = '青禾' if key == 'rename' and stage == 'again' and who == 'L' else NAMES.get(who, '我')
            require(m == dict(name=label, id=who or '', type=kind, image='fixture:lamp' if who == 'L' else '',
                              text=words, version=version, partial=partial), (key, stage, 'credit', m))
    return ''.join(r[1] for r in rows[1:]) or '-', len(stats)


def sample(rows):
    # These five histories have different causes. Restrict the projection to what is actually readable.
    out = {}
    for key in ['named-NS', 'no-model', 'blank', 'end', 'old-missing']:
        row, = [r for r in rows if r['id'] == key]
        vm = row['frames'][-1]['view']
        require(not vm['error'] and not vm['retry'], key)
        out[key] = [[r['name'], r['image'], r['text']] for r in vm['rows']]
    require(all(v == [['我', '', ASK], ['阿芜', '', '我在北渡等。']] for v in out.values()), 'projection')
    return out


def verify(cases, rows):
    require(set(ROUTES) == {c['id'] for c in cases} and len(cases) == len(ROUTES), 'matrix')
    table = {}
    counts = Counter()
    print('case / planned / attempts (* director) / saved in order / statistics rows')
    for c, row in zip(cases, rows, strict=True):
        key = c['id']
        who, count = inspect(c, row)
        table[key] = row
        print(key, *(s.replace(' ', '|') for s in ROUTES[key]), who, count)
        counts.update(points=len(row['frames']), plans=len(row['plans']), calls=len(row['calls']),
                      actors=len(row['history']), directors=len(row['calls'])-len(row['history']),
                      stored=len(row['final']['messages'])-1, stats=count, retries=int(c['follow'] == 'retry'))
    sample(rows)
    pair = [table['same-first-' + k] for k in 'ns']
    require(pair[0]['history'][-1] != pair[1]['history'][-1] and
            pair[0]['calls'][-1]['body'] == pair[1]['calls'][-1]['body'], 'did not isolate speaker IDs')
    tests = [
        ('repeat', lambda r: r['calls'][2].update(host='s.invalid')),
        ('named-shadow', lambda r: r['calls'][1].update(speaking='雪照')),
        ('named-again', lambda r: r['calls'][2].update(answer='雪照')),
        ('rotate-ARENA', lambda r: r['plans'][1]['turns'].pop()),
        ('heard-user', lambda r: r['calls'][3]['body']['messages'][-1].update(content=ASK)),
        ('same-first-n', lambda r: r['history'][-1][1][1].__setitem__(1, 'S')),
        ('switch', lambda r: r['frames'][-1]['view']['rows'][-1].update(id='ax')),
        ('blank', lambda r: r['frames'][-1]['view'].update(stats='本会话 2 轮 · 0 tok')),
        ('open-again', lambda r: r['frames'][3]['view'].update(retry=True)),
        ('old-first', lambda r: r['final']['generation_stats'][0].update(modelConfigId='stale')),
    ]
    for key, mutate in tests:
        case, = [c for c in cases if c['id'] == key]
        bad = deepcopy(table[key])
        mutate(bad)
        try:
            inspect(case, bad)
        except ValueError:
            continue
        raise AssertionError(key)
    print('observed', len(rows), dict(counts), 'rejected', len(tests), flush=True)
