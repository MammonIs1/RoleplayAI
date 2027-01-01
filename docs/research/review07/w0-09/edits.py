"""Synthetic edits and independent storage invariants for W0-09. Not app tests."""

from collections import Counter
from copy import deepcopy
import json

from oracle import canonical, graph, require


def memory():
    m = dict(id='m', scope='private', ownerId='p', conversationId='c', worldId='w',
             factClass='confirmed', content='南岸', weight=1.5, pinned=0, source='rule:auto_extract',
             subject='灯会', predicate='地点', createdAt=1, updatedAt=3, expiresAt=None)
    n = dict(id='n1', memoryId='m', action='create', beforeJson=None, afterJson='桥头',
             source='rule:auto_extract', createdAt=1)
    return dict(memories=[m, dict(m, id='keep', content='不动')],
                memory_events=[n, dict(n, id='n2', action='update', beforeJson='桥头', afterJson='南岸',
                                      source='manual_edit', createdAt=3)])


def world():
    w = dict(id='w', name='灯下', summary='', fieldsJson='{}', timeSystemJson='{}', createdAt=1, updatedAt=1)
    s = dict(id='s', worldId='w', scope='global', stateKey='地点', valueJson='"南岸"',
             valueType='string', source='manual', updatedAt=3)
    h = dict(id='h1', stateId='s', oldJson='"码头"', newJson='"桥头"', source='manual',
             sourceMessageId=None, createdAt=2)
    return dict(worlds=[w, dict(w, id='other')],
                world_states=[s, dict(s, id='t', stateKey='终点', valueJson='"桥头"'),
                              dict(s, id='scope', scope='conversation:c', stateKey='风向'),
                              dict(s, id='keep', worldId='other', stateKey='天气')],
                world_state_history=[h, dict(h, id='h2', oldJson='"桥头"', newJson='"南岸"', createdAt=3),
                                     dict(h, id='k', stateId='t')])


def fields():
    p = graph('p')
    f = dict(p['character_fields'][0], id='f', fieldKey='start', label='起点', valueJson='"南岸"',
             inPrompt=0, visibleToOthers=0)
    return dict(characters=p['characters'] + graph('other')['characters'],
                character_fields=[f, dict(f, id='g', sortOrder=1, fieldKey='end', label='终点', valueJson='"桥头"'),
                                  dict(f, id='keep', characterId='other', fieldKey='note')])


def vectors():
    cases = []

    def add(name, action, *, conflict=False, fault=None, retry=False, race='', late=False, pinned=False):
        route = action['route']
        initial = {'memory': memory, 'pin': memory, 'state': world, 'field': fields, 'flags': fields}[route]()
        if pinned:
            initial['memories'][0]['pinned'] = 1
        if route == 'flags':
            initial['character_fields'][0]['inPrompt'] = 1
        table = {'memory': 'memories', 'pin': 'memories', 'state': 'world_states',
                 'field': 'character_fields', 'flags': 'character_fields'}[route]
        competing = []
        if race == 'delete':
            competing = [(f'DELETE FROM {table} WHERE id=?', [action['id']])]
        elif race == 'expire':
            competing = [('UPDATE memories SET factClass=?, updatedAt=? WHERE id=?', ['expired', 44, 'm'])]
        elif race == 'change':
            competing = [('UPDATE world_states SET valueJson=?, updatedAt=? WHERE id=?', ['"西岸"', 44, 's'])]
        require(bool(competing) == bool(race) and (not late or race), name)
        cases.append(dict(id=name, action=action, initial=initial, conflict=conflict or bool(race),
                          fault=fault, retry=retry, race=race, competing=competing, late=late))

    m = dict(route='memory', id='m', text='北岸', cls='confirmed', weight=1.5, pinned=False)
    same = dict(m, text='南岸')
    pin = dict(route='pin', id='m')
    add('m-value', m)
    add('m-create', dict(m, id=None))
    add('m-expire', dict(same, cls='expired'))
    add('m-weight', dict(same, weight=2.0))
    add('m-checkbox', dict(same, pinned=True))
    add('m-pin', pin)
    add('m-unpin', pin, pinned=True)
    add('m-pin-abort', pin, fault=['INSERT', 'memories'])
    add('m-value-abort', m, fault=['UPDATE', 'memories'])
    add('m-event-abort', m, fault=['INSERT', 'memory_events'])
    add('m-event-retry', m, fault=['INSERT', 'memory_events'], retry=True)
    add('m-deleted', m, race='delete')
    add('m-deleted-late', m, race='delete', late=True)
    add('m-deleted-checkbox-late', dict(same, pinned=True), race='delete', late=True)
    add('m-deleted-pin', pin, race='delete')
    add('m-expired-pin', pin, race='expire')
    add('m-expired', m, race='expire')
    add('m-expired-late', m, race='expire', late=True)

    s = dict(route='state', id='s', key='地点', text='北岸')
    add('s-value', s)
    add('s-rename', dict(s, key='起点'))
    add('s-create', dict(s, id=None, key='起点'))
    add('s-other-world', dict(s, id=None, key='天气'))
    add('s-other-scope', dict(s, id=None, key='风向'))
    add('s-duplicate', dict(s, id=None), conflict=True)
    add('s-duplicate-same-value', dict(s, id=None, text='南岸'), conflict=True)
    add('s-rename-clash', dict(s, key='终点'), conflict=True)
    add('s-history-abort', s, fault=['INSERT', 'world_state_history'])
    add('s-value-abort', s, fault=['UPDATE', 'world_states'])
    add('s-value-retry', s, fault=['UPDATE', 'world_states'], retry=True)
    add('s-deleted', s, race='delete')
    add('s-deleted-late', s, race='delete', late=True)
    add('s-changed', s, race='change')
    add('s-changed-late', s, race='change', late=True)

    f = dict(route='field', id='f', key='start', label='起点', text='北岸')
    add('f-value', f)
    add('f-create', dict(f, id=None, key='note', label='笔记'))
    add('f-duplicate', dict(f, id=None), conflict=True)
    add('f-rename-clash', dict(f, key='end'), conflict=True)
    add('f-deleted', f, race='delete')
    add('f-value-abort', f, fault=['INSERT', 'character_fields'])
    flags = dict(route='flags', id='f', flag='inPrompt')
    add('f-disable', flags)
    add('f-deleted-switch', flags, race='delete')
    for reload in (False, True):
        suffix = 'reload' if reload else 'snapshot'
        add('f-off-ai-' + suffix, dict(flags, next='ai', reload=reload))
        add('f-ai-off-' + suffix, dict(flags, flag='ai', next='inPrompt', reload=reload))
    return cases


def item(g, table, key):
    row, = [r for r in g[table] if r['id'] == key]
    return row


def base(c):
    """State left by the other writer before this editor's first write, not SQL output."""
    g = deepcopy(c['initial'])
    if c['race'] == 'delete':
        key = c['action']['id']
        for table, rows in g.items():
            g[table] = [r for r in rows if key not in (r['id'], r.get('memoryId'), r.get('stateId'))]
    elif c['race'] == 'expire':
        item(g, 'memories', 'm').update(factClass='expired', updatedAt=44)
    elif c['race'] == 'change':
        item(g, 'world_states', 's').update(valueJson='"西岸"', updatedAt=44)
    return canonical(g)


def expected(c, number):
    """An accepted second attempt must stand alone, with no effects of the failed one."""
    g = base(c)
    if c['conflict'] or (number == 1 and c['fault']):
        return g
    fresh, now = f'fresh-{number}-1', 100 + number
    a = c['action']
    route, key = a['route'], a['id']
    if route == 'pin':
        m = item(g, 'memories', key)
        m['pinned'] = 1 - m['pinned']
    elif route == 'memory':
        delta = dict(factClass=a['cls'], content=a['text'], weight=a['weight'],
                     pinned=int(a['pinned']), updatedAt=now)
        if key is None:
            g['memories'].append(dict(id=fresh, scope='long', ownerId=None, conversationId=None,
                                      worldId=None, source='manual', subject=None, predicate=None,
                                      createdAt=now, expiresAt=None, **delta))
        else:
            m = item(g, 'memories', key)
            if m['content'] != a['text']:
                g['memory_events'].append(dict(id=fresh, memoryId=key, action='update',
                    beforeJson=m['content'], afterJson=a['text'], source='manual_edit', createdAt=now))
            m.update(delta)
    elif route == 'state':
        delta = dict(stateKey=a['key'], valueJson=json.dumps(a['text'], ensure_ascii=False), updatedAt=now)
        if key is None:
            g['world_states'].append(dict(id=fresh, worldId='w', scope='global',
                                          valueType='string', source='manual', **delta))
        else:
            s = item(g, 'world_states', key)
            g['world_state_history'].append(dict(id=fresh, stateId=key, oldJson=s['valueJson'],
                newJson=delta['valueJson'], source='manual', sourceMessageId=None, createdAt=now))
            s.update(delta)
    elif route == 'field':
        delta = dict(fieldKey=a['key'], label=a['label'], valueJson=json.dumps(a['text'], ensure_ascii=False))
        if key is None:
            g['character_fields'].append(dict(id=fresh, characterId='p', fieldType='text', sortOrder=2,
                                              inPrompt=1, visibleToOthers=1, aiEditable=0, **delta))
        else:
            item(g, 'character_fields', key).update(delta)
    elif route == 'flags':
        f = item(g, 'character_fields', key)
        for step in ('flag', 'next')[:number]:
            column = {'inPrompt': 'inPrompt', 'ai': 'aiEditable'}[a[step]]
            f[column] = 1 - f[column]
    else:
        raise ValueError(route)
    return canonical(g)


def readback(g):
    # JVM JSONObject(bean) omits nulls. The separate raw comparison retains them.
    tables = ('memories', 'memory_events', 'world_states', 'world_state_history', 'character_fields')
    result = {t: [{k: v for k, v in row.items() if v is not None} for row in g.get(t, [])] for t in tables}
    result['elsewhere'] = sorted(m['id'] for m in g.get('memories', [])
                                 if m['conversationId'] in (None, 'elsewhere'))
    return result


def prompt_matches(g, messages):
    system = '\n'.join(body for role, body in messages if role == 'system')
    require('合成试材' in system and ['user', '请继续'] in messages, 'incomplete projection')
    if g.get('characters'):
        require('阿芜' in system, 'missing character control')
    # These short synthetic values occur nowhere else in the base text, history or names.
    fields = {json.loads(f['valueJson']) for f in g.get('character_fields', [])
              if f['characterId'] == 'p' and f['inPrompt']}
    memories = {m['content'] for m in g.get('memories', [])
                if m['ownerId'] is None and m['conversationId'] is None and m['factClass'] != 'expired'}
    seen = {word for word in ('南岸', '北岸', '桥头', '不动') if word in system}
    return seen == fields | memories


def check_visible(before, wanted, snapshots):
    # Only old -> new is legal, including for observers between DAO calls.
    seen_new = False
    for state in snapshots:
        if state == wanted:
            seen_new = True
        elif seen_new or state != before:
            return False
    return True


def inspect(c, row):
    name = c['id']
    require(name == row['id'] and row['initial'] == canonical(c['initial']) and row['base'] == base(c), name)
    observed = dict(row['readback'])
    messages = observed.pop('prompt')
    elsewhere = observed.pop('elsewhere')
    correct = readback(row['final'])
    require(elsewhere == correct.pop('elsewhere') and canonical(observed) == canonical(correct),
            f'{name}: check reopened DAO output')
    trace = row['trace']
    steps = 2 if c['retry'] or 'next' in c['action'] else 1
    require(len(row['attempts']) == steps and row['attempts'][-1]['after'] == row['final'], name)
    require(trace.count(['ready']) == trace.count(['arm']) == 1 and trace[-1] == ['attempt'], name)
    start = trace.index(['ready']) + 1
    if c['late']:
        require(trace[start-2][0] == 'select' and trace[start][0] == 'begin', f'{name}: lost window')
    failures, consumed, before = [], 0, row['base']
    for number, attempt in enumerate(row['attempts'], 1):
        end = trace.index(['attempt'], start)
        segment = trace[start:end]
        start = end + 1
        writes = [x for x in segment if x[0] in ('insert', 'update')]
        errors = [x[-1] for x in writes if x[-1] != 'ok' and not isinstance(x[-1], int)]
        require(errors == ([attempt['error']] if attempt['error'] else []), f'{name}: untraced failure')
        fault = bool(c['fault']) and number == 1
        if fault:
            require(errors == ['save fault'] and [writes[-1][0].upper(), writes[-1][1]] == c['fault'],
                    f'{name}: wrong fault')
        elif errors:
            require(c['conflict'] and errors[0].startswith(('UNIQUE constraint', 'FOREIGN KEY constraint')),
                    f'{name}: unexpected SQL failure')
        count = sum(e[0] in ('commit', 'rollback') for e in segment)
        snapshots = row['visible'][consumed:consumed + count]
        consumed += count
        require(len(snapshots) == count and (snapshots or [before])[-1] == attempt['after'],
                f'{name}: unobserved changes')
        want = expected(c, number)
        if attempt['after'] != want:
            failures.append(f'rows{number}')
        if fault or c['conflict']:
            if attempt['refresh'] or (c['conflict'] and errors):
                # A late FK error is not an intentional refusal by the application.
                failures.append(f'conflict{number}')
        elif attempt['error'] or attempt['refresh'] != 1:
            failures.append(f'completion{number}')
        if not check_visible(before, want, snapshots):
            failures.append(f'visible{number}')
        before = attempt['after']
    require(consumed == len(row['visible']) and start == len(trace), name)
    if not prompt_matches(expected(c, steps), messages):
        failures.append('prompt')
    return failures


def evaluate(cases, rows):
    require(len(cases) == len(rows) == len({r['id'] for r in rows}), 'missing or duplicate capture')
    totals = Counter()
    for c, row in zip(cases, rows, strict=True):
        failures = inspect(c, row)
        totals.update(e[0] for e in row['trace'])
        totals['pass'] += not failures
        totals['terminal-match'] += row['final'] == expected(c, len(row['attempts']))
        print(c['id'], ' '.join(failures) or 'PASS')
    print('TOTAL', len(rows), dict(totals))
    return totals['pass'] == len(rows)


def self_test():
    cases = {c['id']: c for c in vectors()}
    for name, table in [('m-value', 'memory_events'), ('s-value', 'world_states')]:
        c = cases[name]
        old, new = base(c), expected(c, 1)
        partial = dict(new, **{table: old[table]})
        require(check_visible(old, new, [old, new]) and not check_visible(old, new, [new, old]) and
                not check_visible(old, new, [partial, new]), name)
        trace = [['arm'], ['ready'], ['begin', 1], ['commit'], ['attempt']]
        empty = [['system', '合成试材'], ['user', '请继续']]
        row = dict(id=name, initial=old, base=old, final=new, readback=dict(readback(new), prompt=empty), trace=trace,
                   attempts=[dict(error=None, refresh=1, after=new)], visible=[new])
        require(not inspect(c, row), name)
        row['visible'].insert(0, partial)
        trace[2:2] = [['begin', 1], ['commit']]
        require(inspect(c, row) == ['visible1'], name)
    for name in ('m-event-retry', 's-value-retry'):
        c = cases[name]
        require(base(c) == expected(c, 1) != expected(c, 2), name)
    for name in ('f-off-ai-snapshot', 'f-ai-off-snapshot'):
        c = cases[name]
        same = cases[name.replace('snapshot', 'reload')]
        want = expected(c, 2)
        f = item(want, 'character_fields', 'f')
        require(expected(c, 1) != want == expected(same, 2) and
                (f['inPrompt'], f['aiEditable']) == (0, 1), name)
        sample = [['system', '合成试材 阿芜 起点：南岸'], ['user', '请继续']]
        require(prompt_matches(base(c), sample) and not prompt_matches(want, sample), name)
    for name in ('m-deleted', 's-deleted', 'f-deleted-switch'):
        c = cases[name]
        require(canonical(c['initial']) != base(c) == expected(c, 1), name)
    require(all(expected(c, 1) == base(c) for c in cases.values() if c['conflict']), 'conflict guards')
    print('Manual edit oracle: self-test OK')
