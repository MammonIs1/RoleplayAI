"""An expectation of this revision, not a specification for the next revision."""
from collections import Counter
from copy import deepcopy
import json

from oracle import require
from outcome import text
from verify_table import NAMES, PART, ASK, TAIL, candidates

FOLLOW = '在哪儿会合？'
CONTINUE = '（接着你上一条消息的末尾继续往下写。不要重复已有内容、不要总结、不要从头开始，直接从续写处输出正文。）'
ANSWERS = dict(n='我在北渡等。', s='明早开船。', l='我留盏灯。', x='我来带路。')
TEMP = dict(N=.2, S=.3, L=.4)
FULL = {'redo': '改去东岸。', 'more': '就在那座钟下。'}


def rows(db):
    pairs = text(db)
    require(len(pairs) == len(db.get('messages', [])), 'message missing from sequence')
    pins = sorted(db.get('branch_messages', []), key=lambda p: p['position'])
    out = []
    for p, (kind, words) in zip(pins, pairs, strict=True):
        m, = [x for x in db['messages'] if x['id'] == p['messageId']]
        v, = [x for x in db['message_versions'] if x['id'] == p['versionId']]
        require(v['source'] == ('USER_INPUT' if kind == 'USER' else 'AI_GENERATION'), 'source')
        out.append((kind, m['speakerId'], words, v['modelConfigId'], bool(json.loads(v['metadataJson'] or '{}').get('partial'))))
    return out


def history(seq):
    return [['user' if k == 'USER' else 'assistant', i or '', w] for k, i, w, *_ in seq]


def messages(h):
    return [dict(role=r, content=w) for r, _, w in h]


def image(i):
    return 'fixture:lamp' if i == 'L' else ''


def inspect(c, obs):
    key, cast, model = c['id'], c['cast'], c['model']
    first = cast[0]
    plan = 'SL' if cast == 'NSL' else ('SN' if c['link'] == 'N' else cast)
    target = plan[1]
    frames = iter(obs['frames'])
    calls = iter(obs['calls'])
    agents = candidates(c, 0)
    seq, builds, plans, histories, usage = [], [], [], [], []
    version = False
    n = 0
    require(key == obs['id'] and not obs['initial'], key)

    def frame(step):
        f = next(frames)
        require(f['stage'] == step and f['calls'] == n and rows(f['db']) == seq, (key, step, 'timeline'))
        return f

    def settled(step, error=False):
        f = frame(step)
        v, db = f['view'], f['db']
        require(bool(v['error']) == error == v['retry'] and v['mode'] == c['mode'] and v['cast'] == list(cast) and
                v['model'] == ('m' + model if model else ''), (key, step, 'view', v['error']))
        pins = sorted(db.get('branch_messages', []), key=lambda p: p['position'])
        require(len(db.get('message_versions', [])) == len(seq) + int(version), (key, step, 'versions'))
        for j, (msg, pin, (kind, who, words, site, partial)) in enumerate(zip(v['rows'], pins, seq, strict=True)):
            two = j == 2 and version
            require(msg == dict(name=NAMES.get(who, '我'), id=who or '', type=kind, image=image(who), text=words,
                                version=pin['versionId'], mid=pin['messageId'], partial=partial,
                                count=2 if two else 1, page='1/2' if two else ''), (key, step, msg))
            if j == 2 and step != 'first':
                require(msg['mid'] == original['mid'] and (msg['version'] == original['version']) == (words == original['text']), key)
        require(Counter(t['agentId'] for t in db.get('prompt_builds', [])) == Counter(builds), (key, step, 'builds'))
        stats = db.get('generation_stats', [])
        require(Counter((s['model'], s['providerId'], s['modelConfigId'], s['messageId']) for s in stats) ==
                Counter((s, 'p'+s, 'm'+s, pins[j]['messageId']) for s, j in usage), (key, step, 'usage'))
        require(v['stats'].startswith(f'本会话 {len(stats)} 轮 · ') if stats else not v['stats'], (key, step, 'caption'))
        return f

    def call(site, person, single=False, status=200):
        nonlocal n
        item = next(calls)
        n += 1
        body = item['body']
        require(item['host'] == site+'.invalid' and body['model'] == site and item['status'] == status and
                body['temperature'] == TEMP[person] and bool(body.get('stream')) == single and
                item['speaking'] == ('' if single else NAMES[person]) and rows(item['seen']) == seq,
                (key, n, 'call', item['host'], body.get('temperature')))
        return body['messages']

    def group(order):
        plans.append(dict(cast=list(cast), candidates=list(agents.values()), turns=[agents[i][0] for i in order]))
        for i in order:
            site = 'x' if i == c['link'] else i.lower()
            agent = agents[i][0]
            msgs = call(site, i)
            system = msgs[0]['content']
            require(msgs[0]['role'] == 'system' and f'你只以「{NAMES[i]}」的身份发言' in system and
                    [x for x in PART if PART[x] in system] == [i] == [x for x in PART if '暗记'+x in system] and
                    ('批注x' in system) == (site == 'x'), (key, n, 'persona'))
            h = history(seq)
            if i == c['link'] and c['scope'] == 'user':
                # The stored visibility selector also admits the character's own lines,
                # including fresh AGENT messages attributed to that character.
                h = [m for m in h if m[0] == 'user' or m[1] == i]
            histories.append([agent, h])
            outgoing = messages(h)
            if c['suffix'] and outgoing[-1]['role'] == 'user':
                outgoing[-1]['content'] += '\n' + TAIL
            require(msgs[1:] == outgoing, (key, n, 'group history', msgs[1:]))
            builds.append(agent)
            usage.append((site, len(seq)))
            seq.append(('CHARACTER', i, ANSWERS[site], site, False))

    def half(stage, redo):
        f = frame(stage)
        pin = sorted(f['db']['branch_messages'], key=lambda p: p['position'])[2]
        field = first if redo else target
        old = dict(name=NAMES[target], id=target, type='CHARACTER', image=image(target), version=pin['versionId'],
                   text='改去' if redo else seq[2][2], partial=redo)
        extra = None if redo else dict(name=NAMES[target], id='', type='AGENT', image=image(target),
                                       version='', text='就在', partial=True)
        require(f['view'] == dict(fieldId=field, fieldName=NAMES[field], target=old, extra=extra),
                (key, stage, 'projection', f['view']))

    require(frame('dialog')['view']['selected'] == list(cast), key)
    settled('entry')
    seq.append(('USER', None, ASK, None, False))
    group(plan)
    original = settled('first')['view']['rows'][2]
    old = seq[2]
    for step in c['steps']:
        error = False
        if step in ('retry', 'public'):
            group(plan)
        elif step == 'ask':
            seq.append(('USER', None, FOLLOW, None, False))
            later = 'LN' if key == 'more-arena' else plan
            group(later)
        elif step == 'back':
            seq[2] = old
        elif step in ('redo', 'more', 'during'):
            redo = step == 'redo'
            result = c['result']
            error = not model or result in ('cut', 'reject')
            if model:
                msgs = call(model, first, True, 400 if result == 'reject' else 200)
                expected = messages(history(seq[:2 if redo else 3]))
                if not redo:
                    expected.append(dict(role='user', content=CONTINUE))
                require(msgs == expected, (key, 'single history', msgs))
                if result != 'reject':
                    half('half-' + step, redo)
                    if step == 'during':
                        seq[2] = old
                        half('changed', False)
                    partial = result in ('cut', 'stop')
                    words = FULL['redo' if redo else 'more']
                    # The local synthetic source releases its final chunk *after* stop returned.
                    # A transport exception instead of that chunk must leave only the prefix.
                    if result == 'cut':
                        words = words[:2]
                    if redo:
                        version = True
                        seq[2] = ('CHARACTER', target, words, model, partial)
                    else:
                        seq.insert(3, ('AGENT', target, words, model, partial))
        else:
            require(step in ('open', 'cold'), key)
        f = settled(step, error)
        if step == 'open':
            require(f['db'] == previous['db'], key)
        previous = f
    require(next(calls, None) is None and next(frames, None) is None and histories == obs['history'] and
            plans == obs['plans'] and f['db'] == obs['final'], (key, 'end'))
    db = obs['final']
    for v in db['message_versions']:
        rewrite = v['messageId'] == original['mid'] and v['id'] != original['version']
        require(v['parentVersionId'] == (original['version'] if rewrite else None), (key, 'parent'))
    return len(usage), n-len(usage)


def at(obs, name):
    f, = [f for f in obs['frames'] if f['stage'] == name]
    return f


def sample(observations):
    by = {o['id']: o for o in observations}
    data = {}
    for key in ('redo', 'more', 'redo-twins', 'more-twins', 'switch-before', 'switch-after', 'switch-during'):
        o = by[key]
        before = at(o, 'first')['view']['rows']
        after = at(o, 'open')['view']['rows']
        def clean(visible):
            return [[m['name'], m['id'], m['text']] for m in visible]
        single = [x for x in o['calls'] if x['body'].get('stream')][-1]
        data[key] = dict(before=clean(before), after=clean(after), site=single['host'][0],
                         used=[m['content'] for m in single['body']['messages']])
    return data


def verify(cases, observations):
    require(len(cases) == len(observations) == 30, 'scope')
    by = {c['id']: (c, o) for c, o in zip(cases, observations, strict=True)}
    require(len(by) == len(cases), 'duplicate trial')
    counts = Counter()
    for k, (c, o) in by.items():
        group, single = inspect(c, o)
        counts.update(frames=len(o['frames']), plans=len(o['plans']), group=group, single=single,
                      stream_views=sum(f['stage'].startswith('half-') for f in o['frames']),
                      retries='retry' in c['steps'], replies=len(o['final']['messages'])-2,
                      versions=len(o['final']['message_versions'])-2, stats=len(o['final']['generation_stats']))
    demos = sample(observations)
    a, b, d = [demos['switch-' + p] for p in ('before', 'after', 'during')]
    require(a['after'] == b['after'] == d['after'] and a['used'] != b['used'] == d['used'], 'same scene, different antecedents')
    require(all(by['switch-'+p][1]['calls'][-2]['body'] == by['switch-before'][1]['calls'][-2]['body']
                for p in ('after', 'during')), 'same first recipient on next turn')
    require(by['redo-missing'][1]['calls'][2]['body'] == by['more-missing'][1]['calls'][2]['body'] ==
            by['call'][1]['calls'][2]['body'], 'two missing actions turn into a group call')
    mutations = [
        ('redo', lambda x: x['calls'][2].update(host='l.invalid')),
        ('more', lambda x: x['calls'][2]['body'].update(temperature=.4)),
        ('redo', lambda x: at(x, 'half-redo')['view'].update(fieldId='L')),
        ('redo', lambda x: at(x, 'half-redo')['view']['target'].update(name='阿芜')),
        ('more', lambda x: at(x, 'half-more')['view']['extra'].update(image='')),
        ('more-helper', lambda x: x['calls'][2]['body']['messages'].pop(1)),
        ('more-helper', lambda x: x['history'][-1][1].pop(2)),
        ('redo-missing', lambda x: at(x, 'redo')['view'].update(retry=False)),
        ('redo-stop', lambda x: at(x, 'open')['view']['rows'][2].update(partial=False)),
        ('more-cut', lambda x: x['calls'][3]['body']['messages'][-1].update(content='')),
        ('switch-after', lambda x: at(x, 'open')['view']['rows'][3].update(type='CHARACTER')),
        ('switch-before', lambda x: x['calls'][3]['body']['messages'][2].update(content=FULL['redo'])),
        ('more-arena', lambda x: x['plans'][1].update(turns=['char:S', 'char:L'])),
        ('redo-same-site', lambda x: at(x, 'redo')['view']['rows'][2].update(page='2/2')),
    ]
    for key, change in mutations:
        c, obs = deepcopy(by[key])
        change(obs)
        try:
            inspect(c, obs)
        except ValueError:
            continue
        raise AssertionError('accepted altered witness: '+key)
    print('cases', len(by), dict(counts), 'rejected controls', len(mutations))
    for key, (_, obs) in by.items():
        r = at(obs, 'open')['view']['rows']
        print(key, ''.join(i['host'][0] for i in obs['calls']),
              ''.join(i['id']+('+' if i['type'] == 'AGENT' else '')+('?' if i['partial'] else '') for i in r[1:]))
