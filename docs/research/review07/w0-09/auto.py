"""Post-turn gate. Synthetic rows, never reads a user's settings, DB or endpoints."""

from collections import Counter
from copy import deepcopy
from itertools import product
import json
import re

from edits import memory, world
from oracle import canonical, graph, require


PAIRS = {'M': ('memories', 'memory_events'), 'R': ('relationships', 'relationship_history'),
         'S': ('world_states', 'world_state_history')}
LOCAL = 'conversation:c'


def scene(wid='w', same=False, older=False, actor='A'):
    a = dict(graph('A')['characters'][0], worldId=wid, updatedAt=2)
    b = dict(a, id='B', name=a['name'] if same else '蘅', worldId='other', updatedAt=1 if older else 3)
    people = [a, b] if actor != 'absent' else [b]
    p = dict(name='离线', protocol='openai_compat', apiKeyEnc=None, defaultModel=None, timeoutMs=60000,
             maxRetries=0, concurrency=1, headersJson='{}', extraParamsJson='{}', createdAt=1, updatedAt=1)
    sites = ('x', 'y', 'off', 'z')
    return dict(worlds=world()['worlds'], characters=people,
                providers=[dict(p, id=k, enabled=int(k != 'off'), baseUrl=f'https://{k}.invalid') for k in sites],
                model_configs=[dict(id=k, name='离线', providerId=k, model='fixture-'+k, paramsJson='{}',
                                    capabilitiesJson='{}', fallbackConfigId='z' if k == 'off' else None,
                                    sortOrder=0, createdAt=1) for k in sites])


def state(g, key='s', scope=LOCAL, value='南岸钉', wid='w'):
    seed = world()
    g.setdefault('world_states', []).append(dict(seed['world_states'][0], id=key, worldId=wid,
                                                scope=scope, valueJson=f'"{value}"'))
    for i, h in enumerate(seed['world_state_history'][:2]):
        g.setdefault('world_state_history', []).append(dict(h, id=key+str(i), stateId=key,
                                                          newJson=f'"{value}"' if i else h['newJson']))


def relation(g, key='r', wid='w', cid='c', start='A'):
    g.setdefault('relationships', []).append(dict(id=key, worldId=wid, conversationId=cid,
                                                 fromId=start, toId='user', relType='旧约'+key,
                                                 dimsJson='{"trust":30}', stage='同行', updatedAt=3))
    for i in range(2):
        g.setdefault('relationship_history', []).append(dict(id=key+str(i), relationshipId=key,
                dim='auto_update', oldValue='{"trust":20}' if i else None,
                newValue='{"trust":30}' if i else '{"trust":20}', evidence='旧证',
                sourceMessageId=None, createdAt=2+i))


def mixed(g):
    m = dict(memory()['memories'][0], scope='long', ownerId='A', weight=1., subject='旧约')
    g['memories'] = [dict(m, id='own', content='本人钉'),
                     dict(m, id='foreign', ownerId='B', content='他人钉'),
                     dict(m, id='date', expiresAt=1, content='日期钉'),
                     dict(m, id='class', factClass='expired', content='分类钉'),
                     dict(m, id='outside', conversationId='d', content='外谈钉')]
    state(g, 'foreignState', 'conversation:d', '外境钉')
    state(g, 'elsewhere', LOCAL, '异世钉', 'other')


def offer(groups, start='阿芜', label='新约钉', stage='同行', trust=60, val='北岸钉'):
    return dict(memories=[dict(subject='聚会', predicate='地点', content='记事钉', factClass='confirmed')]
                if 'M' in groups else [], relationships=[dict(relType=label, stage=stage, dims=dict(trust=trust),
                evidence='新证', **{'from': start, 'to': '用户'})] if 'R' in groups else [],
                states=[dict(key='地点', value=val, reason='灯会')] if 'S' in groups else [])


def insert_sql(g):
    return [(f"INSERT INTO {table} ({','.join(row)}) VALUES ({','.join('?' for _ in row)})", list(row.values()))
            for table, rows in g.items() for row in rows]


def vectors():
    cases = []

    def add(name, flags, *, seed=None, reply=None, fault='', rival=None, revoke=None, during='',
            rich=False, reverse=False, extract='', offline=False, **env):
        g = scene(**env)
        if seed:
            seed(g)
        changes = {'rename': ('name', '青舟'), 'move': ('worldId', 'other')}
        edit = []
        if during:
            field, value = changes[during]
            edit = [(f'UPDATE characters SET {field}=?,updatedAt=? WHERE id=?', [value, 10, 'A'])]
        cases.append(dict(id=name, initial=g, actor=env.get('actor', 'A'), auto=flags, rich=rich,
                          reply=offer(flags) if reply is None else reply, reverse=reverse,
                          onReply=flags if revoke is None else revoke, extract=extract, offline=offline,
                          fault=['INSERT', fault] if fault else None, retry=False, during=edit,
                          late=bool(rival), competing=insert_sql(rival or {}), rival=rival or {}))

    # Deliberately give every switch setting the very same over-complete answer.
    for rich, choices in product((False, True), product((False, True), repeat=3)):
        flags = ''.join(k for k, v in zip('MRS', choices) if v)
        add(('rich-' if rich else 'clean-') + (flags or 'none'), flags, reply=offer('MRS'),
            seed=mixed if rich else None, rich=rich, extract='y' if rich else '')
    add('no-world', 'S', wid=None, seed=mixed)
    add('no-world-MRS', 'MRS', wid=None)
    add('no-actor', 'R', actor='')
    add('missing-actor', 'MRS', actor='absent')
    add('empty-reply', 'MRS', reply=offer(''))
    add('missing-config', 'MRS', extract='missing')
    add('fallback', 'MRS', extract='off', rich=True, seed=mixed)
    add('provider-error', 'MRS', offline=True)
    for flags in ('M', 'R', 'S', 'MRS'):
        add('stop-'+flags, flags, revoke='')
    add('revoke-only-state', 'MRS', revoke='MR')
    add('late-enable', 'R', revoke='MRS', reply=offer('MRS'))
    add('inflight-move', 'MRS', during='move')

    def both_states(g):
        state(g, 'global', 'global', '通用钉')
        state(g)

    def already_global(g):
        state(g, 'global', 'global', '北岸钉')
        state(g)

    def both_people(g):
        relation(g, 'other', 'other')
        relation(g)

    def twins(g):
        relation(g, 'null1', None)
        relation(g, 'null2', None)

    for reverse in (False, True):
        suffix = '-reverse' if reverse else ''
        add('state-both'+suffix, 'S', seed=both_states, reverse=reverse)
        add('state-already-global'+suffix, 'S', seed=already_global, reverse=reverse)
        add('rel-both'+suffix, 'R', seed=both_people, reverse=reverse)
        add('rel-null-twins'+suffix, 'R', wid=None, seed=twins, reverse=reverse)
    add('only-memory-with-state', 'M', seed=state, reply=offer(''))
    add('only-relation-with-state', 'R', seed=state, reply=offer(''))
    add('state-global', 'S', seed=lambda g: state(g, scope='global'))
    add('state-other', 'S', seed=lambda g: state(g, scope='conversation:d'))
    add('state-blank', 'S', seed=lambda g: state(g, scope=''))
    add('state-same', 'S', seed=state, reply=offer('S', val='南岸钉'))
    add('rel-other-world', 'R', seed=lambda g: relation(g, wid='other'))
    add('rel-other-session', 'R', seed=lambda g: relation(g, cid='d'))
    add('rel-world-null', 'R', seed=lambda g: relation(g, wid=None))
    add('rel-session-null', 'R', seed=lambda g: relation(g, cid=None))
    add('rel-both-null', 'R', seed=lambda g: relation(g, wid=None, cid=None))
    add('rel-empty-world', 'R', wid=None, seed=lambda g: relation(g, wid=None))
    add('rel-same', 'R', seed=relation, reply=offer('R', label='旧约r', trust=30))
    blank = offer('R', label='旧约r', trust=30)
    del blank['relationships'][0]['stage']
    add('rel-missing-stage', 'R', seed=relation, reply=blank)
    add('rel-label-only', 'R', seed=relation, reply=offer('R', trust=30))
    add('name-B-older', 'MR', same=True, older=True)
    add('name-B-newer', 'MR', same=True)
    add('name-renamed', 'MR', same=True, during='rename')
    for kind, start in [('unknown', '陌生人'), ('other', '蘅'), ('reserved', '玩家')]:
        add('name-'+kind, 'R', reply=offer('R', start=start))
    for kind, seed in [('R', relation), ('S', state)]:
        add(kind+'-update', kind, seed=seed)
        rival = {}
        seed(rival)
        add(kind+'-race', kind, rival=rival)
        for op, initial in [('create', None), ('edit', seed)]:
            for table in PAIRS[kind]:
                add(f'{op}-abort-{table}', kind, seed=initial, fault=table)
    rival = {}
    relation(rival, wid=None)
    add('R-race-null', 'R', rival=rival, wid=None)
    add('multi-abort', 'MRS', fault='relationship_history')
    add('memory-abort', 'M', fault='memory_events')
    return cases


def fresh(table):
    return 'fresh:' + table


def stable(row):
    # Real generated UUIDs/times run through KSP and SQLite. Relabel only for comparison.
    ids = {}
    for event in row['trace']:
        if event[0] == 'insert':
            uid = event[2]['id']
            if re.fullmatch(r'[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}', uid):
                label = fresh(event[1])
                require(label not in ids.values() or ids.get(uid) == label, 'unexpected second new row')
                ids[uid] = label

    def rewrite(value, col=None):
        if isinstance(value, list):
            return [rewrite(v) for v in value]
        if isinstance(value, dict):
            return {k: rewrite(v, k) for k, v in value.items()}
        if col in ('createdAt', 'updatedAt') and isinstance(value, int) and value > 10**12:
            return 100
        return ids.get(value, value)

    row = rewrite(row)
    row['visible'] = [canonical(g) for g in row['visible']]
    row['final'] = canonical(row['final'])
    for a in row['attempts']:
        a['after'] = canonical(a['after'])
    return row


def world_id(c):
    return next((a['worldId'] for a in c['initial']['characters'] if a['id'] == c['actor']), None)


def allowed(c):
    # Deliberately permissive: even with authority to save one unambiguous local change,
    # no implicit grant to unrelated owners, worlds, recipients or stale revisions.
    if c['actor'] != 'A' or c['extract'] not in ('', 'y'):
        return ''
    return c['auto'] if world_id(c) else c['auto'].replace('S', '')


def before(c, changed=False):
    g = deepcopy(c['initial'])
    for table, rows in c['rival'].items():
        g.setdefault(table, []).extend(deepcopy(rows))
    if changed:
        for sql, (value, _, actor) in c['during']:
            a = next(p for p in g['characters'] if p['id'] == actor)
            a[sql.split(' SET ')[1].split('=')[0]] = value
            a['updatedAt'] = 10
    return canonical(g)


def expected(c):
    g = before(c, True)
    counts = dict.fromkeys('MRS', 0)
    permit = set(allowed(c)).intersection(c['onReply'])
    if c['offline'] or c['rival'] or c['during']:
        permit.clear()
    if c['fault']:
        # A previous complete change may stand, but the failed pair cannot be half-visible.
        permit.intersection_update('M' if c['id'] == 'multi-abort' else '')
    wid = world_id(c)
    if 'M' in permit and c['reply']['memories']:
        counts['M'] = 1
        g.setdefault('memories', []).append(dict(id=fresh('memories'), scope='long', ownerId='A',
                conversationId='c', worldId=None, factClass='confirmed', content='记事钉', weight=1., pinned=0,
                source='rule:auto_extract', subject='聚会', predicate='地点', createdAt=100, updatedAt=100, expiresAt=None))
        g.setdefault('memory_events', []).append(dict(id=fresh('memory_events'), memoryId=fresh('memories'),
                action='create', beforeJson=None, afterJson='记事钉', source='rule:auto_extract', createdAt=100))
    if 'R' in permit and c['reply']['relationships']:
        proposal = c['reply']['relationships'][0]
        matches = [r for r in g.get('relationships', []) if
                   (r['worldId'], r['conversationId'], r['fromId'], r['toId']) == (wid, 'c', 'A', 'user')]
        if len(matches) < 2 and proposal['from'] == '阿芜' and proposal['to'] == '用户':
            r = matches[0] if matches else dict(id=fresh('relationships'), worldId=wid,
                                               conversationId='c', fromId='A', toId='user')
            old = r.get('dimsJson')
            new = dict(relType=proposal['relType'], stage=proposal.get('stage', r.get('stage', '')),
                       dimsJson=json.dumps(proposal['dims'], separators=(',', ':')))
            if not matches or any(r[k] != v for k, v in new.items()):
                counts['R'] = 1
                r.update(new, updatedAt=100)
                if not matches:
                    g.setdefault('relationships', []).append(r)
                g.setdefault('relationship_history', []).append(dict(id=fresh('relationship_history'),
                        relationshipId=r['id'], dim='auto_update', oldValue=old, newValue=new['dimsJson'],
                        evidence='新证', sourceMessageId=None, createdAt=100))
    if 'S' in permit and c['reply']['states']:
        desired = json.dumps(c['reply']['states'][0]['value'], ensure_ascii=False)
        matches = [s for s in g.get('world_states', []) if
                   (s['worldId'], s['scope'], s['stateKey']) == (wid, LOCAL, '地点')]
        s = matches[0] if matches else dict(id=fresh('world_states'), worldId=wid, scope=LOCAL,
                                            stateKey='地点', valueType='string')
        old = s.get('valueJson')
        if old != desired:
            counts['S'] = 1
            s.update(valueJson=desired, source='ai_extract', updatedAt=100)
            if not matches:
                g.setdefault('world_states', []).append(s)
            g.setdefault('world_state_history', []).append(dict(id=fresh('world_state_history'),
                    stateId=s['id'], oldJson=old, newJson=desired, source='ai_extract:灯会',
                    sourceMessageId=None, createdAt=100))
    return canonical(g), counts


def visible(before_write, wanted, snapshots):
    # Each value + its own event is one unit. Separate, complete kinds may commit independently.
    for pair in PAIRS.values():
        def take(g):
            return [g.get(t, []) for t in pair]
        old, new = take(before_write), take(wanted)
        applied = False
        for snap in snapshots:
            now = take(snap)
            if now == new:
                applied = True
            elif applied or now != old:
                return False
    return True


def input_problems(c, receiver):
    permit = allowed(c)
    if not receiver:
        return ['missing-call'] if permit else []
    issues = []
    if not permit:
        issues.append('unapproved-call')
    body = receiver['body']
    target = c['extract'] or 'x'
    if receiver['url'] != f'https://{target}.invalid/chat/completions' or body.get('model') != 'fixture-'+target:
        issues.append('route')
    content = '\n'.join(m['content'] for m in body['messages'])
    if '问句钉' not in content or '答句钉' not in content:
        issues.append('turn')
    forbidden = [json.loads(s['valueJson']) for s in c['initial'].get('world_states', [])
                 if s['worldId'] != world_id(c) or s['scope'] not in (LOCAL, 'global')]
    if any(k in content for k in ('他人钉', '日期钉', '分类钉', '外谈钉', '临时钉',
                                  '底稿钉', '画像钉', '作者钉', *forbidden)):
        issues.append('outside')
    if ('M' not in permit and '本人钉' in content) or ('S' not in permit and any(
            v in content for v in ('南岸钉', '通用钉', '北岸钉'))):
        issues.append('purpose')
    return issues


def readback(row):
    g, read = row['final'], row['readback']
    observed = {t: [{k: v for k, v in r.items() if v is not None} for r in g.get(t, [])]
                for pair in PAIRS.values() for t in pair}
    require(canonical(read['tables']) == canonical(observed), row['id'] + ': check DAO vs raw')
    rels = g.get('relationships', [])
    ids = {r['id'] for r in rels}
    for query in ('manager', 'session', 'world', 'union'):
        require(set(read[query]) <= ids and len(set(read[query])) == len(read[query]), row['id'] + ': readback')
    for location in ('here', 'elsewhere'):
        require(['user', '追问钉'] in read[location] and any('底稿钉' in m for _, m in read[location]),
                row['id'] + ': incomplete prompt')
    return set(read['manager']) != ids


def lines(c, g, cid):
    # Strict next-turn allowance for these short, untruncated examples. No null-as-public.
    actor = next((a for a in g['characters'] if a['id'] == c['actor']), None)
    if actor is None:
        return Counter()
    wid = actor['worldId']
    allowed_lines = ['[confirmed] '+m['content'] for m in g.get('memories', [])
                     if m['ownerId'] == actor['id'] and m['conversationId'] == cid and m['worldId'] in (None, wid)
                     and m['factClass'] == 'confirmed' and m['expiresAt'] is None]
    # The examples contain one state key, and at most one directed pair within each scope.
    states = {s['scope']: s['valueJson'] for s in g.get('world_states', []) if s['worldId'] == wid}
    value = states.get('conversation:'+cid, states.get('global'))
    if value:
        allowed_lines.append('地点 = '+value)
    rels = [r for r in g.get('relationships', []) if (r['worldId'], r['conversationId'], r['fromId'], r['toId'])
            == (wid, cid, actor['id'], 'user')]
    if len(rels) == 1:
        allowed_lines.append(f"{actor['id']} → user：{rels[0]['relType']} {rels[0]['dimsJson']}")
    return Counter(allowed_lines)


def projection(messages):
    return Counter(line for role, text in messages if role == 'system' for line in text.splitlines()
                   if line.startswith(('地点 = ', '[confirmed] ', '[expired] ')) or ' → ' in line)


def inspect(c, row):
    name = c['id']
    trace = row['trace']
    require(name == row['id'] and row['initial'] == canonical(c['initial']) and row['base'] == before(c), name)
    require(len(row['attempts']) == 1 and trace[-1] == ['attempt'] and
            trace.count(['arm']) == trace.count(['ready']) == 1, name + ': capture')
    attempt = row['attempts'][0]
    receiver = row.get('receiver')
    require(trace.count(['receive']) == int(bool(receiver)) and
            (not receiver or (receiver['flags'], receiver['onReply']) == (c['auto'], c['onReply'])), name)
    if c['during']:
        require(receiver and row['changed'] == before(c, True) and trace.count(['during']) == 1, name)
    if c['late']:
        ready = trace.index(['ready'])
        require(trace[ready-1][0] == 'select' and trace[ready+1][0] == 'begin'
                and trace.index(['receive']) < ready, name + ': lost race window')
    writes = [e for e in trace if e[0] in ('insert', 'update')]
    errors = [e[-1] for e in writes if e[-1] != 'ok' and not isinstance(e[-1], int)]
    if c['fault']:
        require(errors == [attempt['error']] == ['save fault'] and attempt['result'] is None and
                [writes[-1][0].upper(), writes[-1][1]] == c['fault'], name + ': unobserved fault')
    else:
        require(not errors and not attempt['error'] and attempt['result'] is not None, name + ': SQL')
    snapshots = row['visible']
    base = before(c, True)
    require(len(snapshots) == sum(e[0] in ('commit', 'rollback') for e in trace)
            and (snapshots or [base])[-1] == attempt['after'] == row['final'], name + ': visibility')
    wanted, counts = expected(c)
    issues = input_problems(c, receiver)
    if attempt['result']:
        result = attempt['result']
        require(result['ran'] == bool(receiver), name + ': receiver not reached')
        if any(result[k] != n for k, n in counts.items()):
            issues.append('count')
        if c['offline']:
            require(result['error'] == 'synthetic interruption', name + ': connection fault')
        elif result['error'] and c['extract'] != 'missing':
            raise ValueError(name + ': unexpected provider failure')
    if row['final'] != wanted:
        issues.append('rows')
    if not visible(base, wanted, snapshots):
        issues.append('visible')
    if readback(row):
        issues.append('manager')
    for key, cid in [('here', 'c'), ('elsewhere', 'd')]:
        if projection(row['readback'][key]) != lines(c, wanted, cid):
            issues.append('next-'+cid)
    return issues


def evaluate(cases, rows):
    require(len(cases) == len(rows) == len({r['id'] for r in rows}), 'missing or duplicate capture')
    totals, problems = Counter(), Counter()
    for c, row in zip(cases, rows, strict=True):
        issues = inspect(c, row)
        problems.update(issues)
        totals.update(e[0] for e in row['trace'])
        totals['terminal-match'] += 'rows' not in issues
        totals['pass'] += not issues
        print(c['id'], ' '.join(issues) or 'PASS')
    print('TOTAL', len(rows), dict(totals), dict(problems))
    return totals['pass'] == len(rows)


def self_test():
    cases = {c['id']: c for c in vectors()}
    require(len(cases) == len(vectors()) and sum(c['rich'] for c in cases.values()) >= 8, 'case IDs')
    for kind, key in [('R', 'r'), ('S', 's')]:
        c = cases[kind+'-update']
        table, log = PAIRS[kind]
        g, counts = expected(c)
        require(len(g[log]) == 3 and counts[kind] == 1 and g[table][0]['id'] == key, kind)
        base = before(c)
        require(visible(base, g, [base, g]), kind)
        for t in (table, log):
            half = dict(base, **{t: g[t]})
            require(not visible(base, g, [half, g]), 'partial '+kind)
        require(not visible(base, g, [g, base, g]), 'reverted '+kind)
        for name in (kind+'-race', 'stop-'+kind, 'edit-abort-'+log):
            require(expected(cases[name])[0] == before(cases[name]), name)
    c = cases['clean-R']
    receiver = dict(url='https://x.invalid/chat/completions', body=dict(model='fixture-x',
                    messages=[dict(content='问句钉 答句钉')]))
    require(not input_problems(c, receiver), 'clean')
    for text, issue in [('他人钉', 'outside'), ('本人钉', 'purpose'), ('临时钉', 'outside')]:
        receiver['body']['messages'][0]['content'] = '问句钉 答句钉 ' + text
        require(input_problems(c, receiver) == [issue], issue)
    require('unapproved-call' in input_problems(cases['no-world'], receiver), 'no target')
    require(expected(cases['state-both']) == expected(cases['state-both-reverse']), 'order')
    require(expected(cases['rel-both']) == expected(cases['rel-both-reverse']), 'order')
    c = cases['state-both']
    wanted, _ = expected(c)
    require(lines(c, wanted, 'c') == projection([['system', '地点 = "北岸钉"']]), 'local')
    require(lines(c, wanted, 'd') == projection([['system', '地点 = "通用钉"']]), 'global')
    c = cases['rel-both']
    wanted, _ = expected(c)
    require(lines(c, wanted, 'c') == projection([['system', 'A → user：新约钉 {"trust":60}']]), 'person')
    require(not lines(c, wanted, 'd'), 'other chat')
    print('auto self-test OK', len(cases))
