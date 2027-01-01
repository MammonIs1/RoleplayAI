"""Independent fixtures and decision rules, not a snapshot of current failures."""

from collections import Counter
from copy import deepcopy
import json


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def canonical(graph):
    return {table: sorted(rows, key=lambda r: json.dumps(r, sort_keys=True))
            for table, rows in graph.items() if rows}


def join(*graphs):
    result = {}
    for graph in graphs:
        for table, rows in graph.items():
            result.setdefault(table, []).extend(deepcopy(rows))
    return canonical(result)


def graph(k='a'):
    # Full expected DB rows; every message, position, lock, greeting and field matters.
    return {
        'conversations': [dict(id=k, title='灯下', mode='ROLEPLAY', activeBranchId=k,
                               modelConfigId=None, reasoningLevel=None, temperature=None, titleAuto=0,
                               characterIdsJson=f'["{k}"]', orchestratorPolicy='fixed', promptPresetId=None,
                               archived=0, settingsJson='{}', createdAt=1, updatedAt=2)],
        'messages': [dict(id=k, conversationId=k, speakerId=k, speakerType='CHARACTER', createdAt=2)],
        'message_versions': [dict(id=k, messageId=k, content='南岸见', contentType='text', metadataJson='{}',
                                  source='AI_GENERATION', parentVersionId=None, modelConfigId=None,
                                  paramsJson=None, createdAt=2)],
        'branches': [dict(id=k, conversationId=k, name='主线', parentBranchId=None, forkMessageId=None,
                          forkPosition=None, isMain=1, createdAt=1)],
        'branch_messages': [dict(branchId=k, position=1, messageId=k, versionId=k, deleted=0,
                                 insertedAt=None, locked=0)],
        'characters': [dict(id=k, name='阿芜', avatarUri=None, worldId=None, modelConfigId=None,
                            promptPresetId=None, promptOverride=None, greeting=None, behaviorRulesJson='[]',
                            visibilityJson='{}', genParamsJson='{}', createdAt=1, updatedAt=2)],
        'character_fields': [dict(id=k, characterId=k, fieldKey='note', label='笔记', fieldType='text',
                                  valueJson='"河边"', sortOrder=0, inPrompt=1, visibleToOthers=1, aiEditable=0)],
    }


def export(rows):
    # Only the v3 wire representation, not a call to the production exporter.
    root = dict(app='RoleplayAI', schemaVersion=3, exportedAt=1234567890000)
    for table, data in deepcopy(rows).items():
        name, *rest = table.split('_')
        for row in data:
            row.pop('greeting', None)
            row.pop('locked', None)
            for key in ('titleAuto', 'archived', 'isMain', 'deleted', 'inPrompt', 'visibleToOthers', 'aiEditable'):
                if key in row:
                    row[key] = bool(row[key])
        root[name + ''.join(k.title() for k in rest)] = data
    return root


def source(tag, obj, cut=False):
    text = json.dumps(obj, ensure_ascii=False, separators=(',', ':')) if isinstance(obj, dict) else obj
    return dict(tag=tag, text=text, cut=cut)


def vectors():
    a = graph()
    root = export(a)
    regular = source('A', root)
    body = graph()
    body['message_versions'][0]['content'] = '北岸见'
    field = graph()
    field['character_fields'][0]['valueJson'] = '"桥头"'
    b = source('body', export(body))
    f = source('field', export(field))
    other = source('other', export(graph('b')))
    require(all(len(x['text'].encode()) == len(regular['text'].encode()) and x['text'] != regular['text']
                for x in (b, f, other)), 'same bytes-length controls')
    broken = deepcopy(root)
    broken['characterFields'][0]['characterId'] = 'absent'
    bad_fk = source('no-parent', broken)
    new_schema = source('future', dict(root, schemaVersion=99))
    wrong_type = source('object', dict(root, messages={}, messageVersions=[], branchMessages=[]))
    missing = source('null', None)
    cut = source('cut', root, True)
    invalid = source('invalid', '{')
    local = graph('keep')
    local['characters'][0].update(name='青禾', greeting='别改我')
    local['branch_messages'][0]['locked'] = 1
    more = {
        'messages': [dict(a['messages'][0], id='m2', speakerType='USER', speakerId=None, createdAt=3)],
        'message_versions': [dict(a['message_versions'][0], id='v2', messageId='m2', content='新一问',
                                  source='USER_INPUT', createdAt=3)],
        'branch_messages': [dict(a['branch_messages'][0], position=2, messageId='m2', versionId='v2', locked=1)],
        'character_fields': [dict(a['character_fields'][0], id='f2', fieldKey='route', valueJson='"本机"')],
    }
    conflict = join(a, more)
    conflict['characters'][0]['greeting'] = '新开场'
    conflict['characters'][0]['name'] = '未央'
    conflict['branch_messages'][0]['locked'] = 1
    cases = []

    def add(name, policy, *, first=regular, second=None, initial=None, extra=None, edit=None,
            late=False, fault=False, cancel=False, repeat=False):
        cases.append(dict(id=name, policy=policy, first=first, second=second or first, late=late,
                          initial=join(local if initial is None else initial), extra=extra or {},
                          edit=edit or [], fault=fault, cancel=cancel, repeat=repeat))

    add('empty', 'apply', initial={})
    add('independent', 'apply', repeat=True)
    add('unrelated-edit', 'flex', edit=[('UPDATE characters SET name=? WHERE id=?', ['白露', 'keep'])])
    add('same-existing', 'same', initial=join(local, a))
    add('cancel', 'cancel', cancel=True, repeat=True)
    add('cancel-changed', 'cancel', cancel=True, second=b, extra=conflict)
    plus = source('more', dict(root, characters=root['characters'] + export(graph('b'))['characters']))
    for s in (b, f, other, source('smaller', dict(root, characterFields=[])), plus, bad_fk, missing, cut, invalid):
        add('second-' + s['tag'], 'source', second=s)
    add('before-conflict', 'local', initial=join(local, conflict))
    add('new-local', 'local', extra=conflict)
    add('new-local-at-tx', 'local', extra=conflict, late=True)
    add('new-child', 'local', initial=join(local, a), extra=more)
    add('edited-content', 'local', initial=join(local, a),
        edit=[('UPDATE message_versions SET content=? WHERE id=?', ['本机答', 'a'])])
    add('edited-field', 'local', initial=join(local, a),
        edit=[('UPDATE character_fields SET valueJson=? WHERE id=?', ['"本机"', 'a'])])
    add('changed-lock', 'local', initial=join(local, a),
        edit=[('UPDATE branch_messages SET locked=? WHERE branchId=?', [1, 'a'])])
    add('both-changed', 'local', extra=conflict, second=b)
    add('late-abort', 'abort', fault=True)
    add('late-abort-conflict', 'local', fault=True, extra=conflict)
    for s in (missing, cut, invalid, new_schema, wrong_type, bad_fk):
        add('first-' + s['tag'], 'bad', first=s)
    return cases


def expected_local(c):
    # Derive the intended local values independently of the SQL used to stage each edit.
    base = join(c['initial'], c['extra'])
    if c['edit']:
        table, key, marker, field, new = {
            'unrelated-edit': ('characters', 'id', 'keep', 'name', '白露'),
            'edited-content': ('message_versions', 'id', 'a', 'content', '本机答'),
            'edited-field': ('character_fields', 'id', 'a', 'valueJson', '"本机"'),
            'changed-lock': ('branch_messages', 'branchId', 'a', 'locked', 1),
        }[c['id']]
        row, = (r for r in base[table] if r[key] == marker)
        row[field] = new
    return canonical(base)


def check_capture(c, row):
    trace, name = row['trace'], c['id']
    require(row['id'] == name and row['initial'] == c['initial'], f'{name}: setup')
    require(row.get('base') == expected_local(c), f'{name}: local change not exercised')
    phases = ['preview'] + ['cancel'] * c['cancel'] + ['confirm'] + ['repeat'] * c['repeat']
    require([e[0] for e in trace if e[0] in phases] == phases, f'{name}: step sequence')
    require(all(row[p]['busy'] is False for p in phases), f'{name}: unfinished state')
    require(trace.count(['local']) == 1 and trace.index(['preview']) < trace.index(['local']) <
            trace.index(['confirm']), f'{name}: local boundary')
    if c['late']:
        require(trace[trace.index(['local']) + 1] == ['begin', 1], f'{name}: missing tx interval')
    reads = []
    for event in trace:
        if event[0] == 'open':
            _, which, tag = event
            src = c[which]
            require(src['tag'] == tag, f'{name}: source')
            if src['text'] is not None:
                reads.append(35 if src['cut'] else len(src['text'].encode()))
    require(reads == [e[1] for e in trace if e[0] == 'close'], f'{name}: stream length or close')
    require(['open', 'first', c['first']['tag']] in trace[:trace.index(['preview'])], f'{name}: no preview input')
    require(row['readback'] == readback(row['final']), f'{name}: generated DAO disagrees with raw rows')


def readback(data):
    versions = {v['id']: v['content'] for v in data.get('message_versions', [])}
    positions = sorted(data.get('branch_messages', []), key=lambda bm: bm['position'])
    fields = sorted(data.get('character_fields', []), key=lambda field: field['id'])
    return {k: dict(history=[[bm['messageId'], bm['versionId'], versions[bm['versionId']], bool(bm['locked'])]
                             for bm in positions if bm['branchId'] == k and not bm['deleted']],
                    fields=[[f['id'], f['valueJson']] for f in fields if f['characterId'] == k])
            for k in ('a', 'b', 'keep')}


def attempts(row):
    data = {}
    for e in row['trace']:
        if e[0] == 'insert':
            data.setdefault(e[1], []).append(e[2])
    return canonical(data)


def expected_preview():
    return dict(exportedAt=1234567890000, schemaVersion=3, conversations=1, messages=1, versions=1,
                characters=1, worlds=0, memories=0, agents=0, knowledge=0, providers=0, modelConfigs=0,
                citations=0, bindings=0, agentRuns=0, runSteps=0, toolRuns=0)


def verdict(c, row):
    trace, policy = row['trace'], c['policy']
    before, after = row['preview'], row['confirm']
    p, msg = before['preview'], after['message'] or ''
    base, final, attempted = row['base'], row['final'], attempts(row)
    commits, rollbacks = trace.count(['commit']), trace.count(['rollback'])
    ok = (msg.startswith('导入成功：') and '1 会话 / 1 消息 / 1 版本' in msg and '1 角色' in msg
          and after['preview'] is None)
    refused = (msg.startswith(('导入失败：', '未写入：', '请重新核对：')) and bool(msg.partition('：')[2])
               and (after['preview'] is None or after['preview'] != p))
    untouched = not attempted and base == final
    stopped = untouched and refused
    target = graph()
    applied = (ok and attempted == target and all(e[-1] == 'ok' for e in trace if e[0] == 'insert')
               and final == join(base, target) and commits == 1 and rollbacks == 0)
    if row['initial'] != row['seen'] or any(e[0] == 'insert' for e in trace[:trace.index(['preview'])]):
        return False, 'preview-wrote'
    if c['repeat'] and (row['repeat'] != after or trace[-2:] != [['confirm'], ['repeat']]):
        return False, 'reused-confirmation'
    if policy == 'bad':
        return stopped and p is None and before == after, 'invalid-input'
    if policy == 'local' and p is None:
        return stopped and before == after, 'conflict-at-preview'
    expected = expected_preview()
    if not p or any(p.get(k) != v for k, v in expected.items()) or before['message']:
        return False, 'unexpected-preview'
    if policy == 'cancel':
        return (untouched and row['cancel'] == after and after['preview'] is None and not msg
                and not any(e[0] == 'open' and e[1] == 'second' for e in trace)), 'cancel'
    if policy == 'abort':
        return (attempted == target and base == final and refused and commits == 0 and rollbacks == 1
                and [e[-1] for e in trace if e[0] == 'insert' and e[-1] != 'ok'] == ['field fault']), 'fault'
    if policy == 'same':
        return untouched and (refused or msg.startswith('没有变化')), 'idempotence'
    if policy == 'local':
        return stopped, 'changed-or-conflicting-local'
    if policy in ('source', 'flex') and stopped:
        return True, 'explicit-stop'
    require(policy in ('source', 'flex', 'apply'), policy)
    return applied, 'apply-preview-only'


def evaluate(cases, rows):
    require(len(rows) == len(cases), 'incomplete observations')
    totals = Counter()
    for c, row in zip(cases, rows):
        check_capture(c, row)
        passed, reason = verdict(c, row)
        status = 'PASS' if passed else 'FAIL'
        totals[status] += 1
        ops = Counter(e[0] for e in row['trace'])
        print(f"{status} {c['id']}: {reason} opens={ops['open']} attempts={ops['insert']} "
              f"commits={ops['commit']} rollbacks={ops['rollback']} "
              f"changed={row['final'] != row['base']} {row['confirm']['message'] or '-'}")
    print(f"PASS {totals['PASS']} FAIL {totals['FAIL']}")
    return totals['FAIL'] == 0


def self_test():
    cases = vectors()
    require(len(cases) == len({c['id'] for c in cases}), 'duplicate test')
    by_id = {c['id']: c for c in cases}
    c = by_id['second-body']
    base = expected_local(c)
    ui = dict(preview=expected_preview(), message=None, busy=False)
    success = dict(preview=None, message='导入成功：1 会话 / 1 消息 / 1 版本 / 1 角色', busy=False)
    reject = dict(preview=None, message='请重新核对：发生变化', busy=False)
    reads = [['open', 'first', 'A'], ['close', len(c['first']['text'].encode())], ['preview'], ['local']]
    writes = [['insert', tab, row, '', 'ok'] for tab, records in graph().items() for row in records]
    frozen = dict(id=c['id'], initial=base, seen=base, base=base, preview=ui, confirm=success,
                  trace=reads + [['begin', 1]] + writes + [['commit'], ['confirm']], final=join(base, graph()),
                  readback=readback(join(base, graph())))
    check_capture(c, frozen)
    require(verdict(c, frozen)[0], 'immutable preview must work')
    stop = dict(frozen, trace=reads + [['confirm']], final=base, confirm=reject)
    require(verdict(c, stop)[0], 'refusal must work')
    require(not verdict(by_id['empty'], stop)[0], 'blanket refusal')
    for part in ('trace', 'final'):
        wrong = deepcopy(frozen)
        if part == 'final':
            wrong['final']['message_versions'][0]['content'] = '北岸见'
        else:
            next(e for e in wrong['trace'] if e[0] == 'insert' and e[1] == 'message_versions')[2]['content'] = '北岸见'
        require(not verdict(c, wrong)[0], 'must inspect value: ' + part)
    rolled = dict(stop, trace=reads + [['begin', 1]] + writes + [['rollback'], ['confirm']])
    require(not verdict(c, rolled)[0], 'rollback is not preflight')
    require(not verdict(c, dict(stop, confirm=success))[0], 'false success')
    require(not verdict(c, dict(frozen, seen=graph()))[0], 'preview mutated local data')
    require(not verdict(c, dict(frozen, final=graph()))[0], 'local rows lost')
    require(not verdict(by_id['new-local'], frozen)[0], 'local change ignored')
    for broken in (dict(frozen, trace=[e for e in frozen['trace'] if e[0] != 'close']),
                   dict(frozen, readback=readback(base))):
        try:
            check_capture(c, broken)
        except ValueError:
            continue
        raise ValueError('missing evidence accepted')
