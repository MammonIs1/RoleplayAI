"""Independent expectations for the baseline and the visibly literal comparison only."""
import json
import re
from oracle import require

OLD, EDIT, NEW, EXT = '沿着西堤走，', '走南堤。', '西灯亮时上船。', '沿着西堤走，请勿上船。'
TITLE, OTHER = '夜航 / 往返', '渡口更正'
WEST, EAST, ASK, END = '西岸末班。', '东岸首班。', '还能改期吗？', '改到明天。'
REMOUNT = {'remount', 'recreate', 'remount-east', 'rename-recreate'}


def doc(chat, title, items):
    text = '# ' + title + '\n\n'
    if not chat:
        text += f'> 导出自 RoleplayAI · TIME · 共 {len(items)} 条消息\n\n---\n\n'
    for label, content in items:
        text += ('## ' + label if chat else f'**{label}**') + ' · TIME\n\n' + content + '\n\n'
        if not chat:
            text += '---\n\n'
    return text


def history(db, branch):
    versions = {v['id']: v for v in db['message_versions']}
    pins = sorted((r for r in db['branch_messages'] if r['branchId'] == branch and not r['deleted']),
                  key=lambda r: r['position'])
    return [versions[r['versionId']]['content'] for r in pins]


def check(case, row, fences):
    k, op, body = case['id'], case['op'], case['text']
    chat = case['entry'] == 'chat'
    stream = op.startswith('stream')
    frames = row['frames']
    require(k == row['id'] and [f['stage'] for f in frames] == ['click', 'return'] +
            (['retitled'] if op == 'between-edit' else []) + ['out'] + (['arrived'] if op == 'stream' else []), k)
    clicks, returned, written = frames[0], frames[1], next(f for f in frames if f['stage'] == 'out')
    begin, db, final = clicks['db'], written['db'], row['final']
    first, out = clicks['view'], written['view']
    west, east, mid, original = [first[s] for s in ('west', 'east', 'target', 'original')]
    require(first['file'] == ('夜航 _ 往返.md' if chat else '夜航_/_往返.md') and first['title'] == TITLE and
            first['pending'] == (not chat) and returned['view']['pending'] == (not chat and op not in REMOUNT) and
            not out['pending'] and first['vid'] == original and first['source'] == body and
            first['speech'] == ('西灯' if stream else body) and
            first['part'] == (stream or op in ('update', 'update-after', 'partial')) and
            first['label'] == ('值班员' if op.startswith('collision') else '智能体' if stream else '林舟'), (k, 'click'))
    require(frames[-1]['db'] == final and len(row['calls']) == int(stream) and
            all(f['calls'] == int(stream) for f in frames) and
            all(c['host'] == 'a.invalid' and c['body']['stream'] for c in row['calls']), (k, 'network'))
    require(history(begin, west) == [WEST, body, ASK, END] and history(begin, east) == [EAST] and
            begin['conversations'][0]['activeBranchId'] == west and begin['conversations'][0]['title'] == TITLE,
            (k, 'source'))
    switched = op in ('remount-east', 'east', 'between-east', 'discard', 'repair')
    other = op in ('new-title', 'between-edit')
    require(db['conversations'][0]['activeBranchId'] == (east if switched else west) and
            db['conversations'][0]['title'] == (OTHER if other else TITLE), (k, 'state'))
    if op == 'between-edit':
        midstate = frames[2]['db']
        require(midstate['conversations'][0]['title'] == OTHER and history(midstate, west) == [WEST, OLD, ASK, END], k)
    if op.startswith('between-') or op == 'update-after':
        require(returned['db'] == begin, k)
    else:
        require(returned['db'] == db, (k, 'after return'))
    versions = {v['id']: v for v in final['message_versions'] if v['messageId'] == mid}
    previous, = [v for v in begin['message_versions'] if v['messageId'] == mid]
    edited = op in ('same', 'edit', 'between-edit', 'discard', 'repair')
    require(versions[original]['content'] == (EXT if op.startswith('update') else body) and
            versions[original]['createdAt'] == previous['createdAt'] and previous['source'] == 'AI_GENERATION' and
            json.loads(previous['metadataJson']).get('partial', False) == (op in ('update', 'update-after', 'partial')) and
            len(versions) == 1 + int(edited or stream), (k, 'versions'))
    def pins(state):
        return [(r['branchId'], r['versionId'], bool(r['deleted'])) for r in state['branch_messages'] if r['messageId'] == mid]

    require(pins(begin) == [(west, original, False)], (k, 'original pin'))
    pinned = original
    if edited or stream:
        v, = [v for i, v in versions.items() if i != original]
        pinned = v['id']
        if edited:
            require(v['content'] == (OLD if op == 'same' else EDIT) and v['source'] == 'USER_EDIT' and
                    v['parentVersionId'] == original, (k, 'edit'))
        else:
            require(v['content'] == ('西灯' if op == 'stream-cut' else NEW) and
                    json.loads(v['metadataJson']).get('partial', False) == (op == 'stream-cut'), (k, 'stream'))
            if op == 'stream':
                require(history(db, west)[1] == OLD and frames[-1]['view']['speech'] == NEW, k)
    require(pins(final) == ([] if op == 'discard' else [(east if op == 'repair' else west, pinned, op == 'delete')]) and
            (west in {b['id'] for b in final['branches']}) == (op not in ('discard', 'repair')), (k, 'final pin'))
    if op in ('rename', 'rename-recreate'):
        require(begin['characters'][0]['name'] == '林舟' and final['characters'][0]['name'] == '周林', k)
    if op.startswith('collision'):
        msg, = [m for m in begin['messages'] if m['id'] == mid]
        require(msg['speakerType'] == ('CHARACTER' if op == 'collision' else 'AGENT') and
                msg['speakerId'] == begin['agents'][0]['id'] == begin['characters'][0]['id'] == 'dock', k)
    return output(case, out, db, west, east, fences)


def output(case, out, db, west, east, fences):
    k, op, body = case['id'], case['op'], case['text']
    chat = case['entry'] == 'chat'
    skip = op == 'cancel' or (not chat and op in REMOUNT)
    failed = op in ('clear-read', 'read-error')
    trace = [] if skip else ['conv'] if op == 'read-error' else ['conv', 'rows']
    require(out['trace'] == trace and out['failures'] == (['injected after conversation'] if chat and op == 'read-error' else []),
            (k, 'read', out['trace'], out['failures']))
    io = [] if skip or failed else ['open:local']
    opened = op not in ('null', 'deny') and bool(io)
    if opened:
        io += ['write'] + ([] if op == 'write' else ['wrote']) + ['close'] + ([] if op == 'close' else ['closed'])
    suffix = ':other' if chat else ':main'
    require(out['separate'] == (chat and bool(io)) and out['io'] == [e + suffix for e in io], (k, 'io', out['io']))
    raw = bytes.fromhex(out['hex'])
    attempted = out['attempt'].encode()
    require(bool(attempted) == opened and raw == (attempted[:4] if op in ('write', 'shortened') else attempted),
            (k, 'bytes'))
    if not opened:
        return 'cancel' if op == 'cancel' else 'lost' if skip else op
    user = '我' if chat else '用户'
    speaker = '林舟'
    if op.startswith('collision') and chat:
        speaker = '值班员'
    if (not chat and op == 'rename') or op == 'rename-recreate':
        speaker = '周林'
    if op.startswith('stream'):
        speaker = '智能体'
    text = {'edit': EDIT, 'between-edit': EDIT, 'stream-end': NEW, 'stream-cut': '西灯', 'update': EXT}.get(op, body)
    items = [(user, WEST), (speaker, text), (user, ASK), ('智能体', END)]
    if op == 'delete':
        del items[1]
    if op in ('east', 'remount-east', 'discard', 'repair'):
        items = [(user, EAST)]
    if op == 'repair':
        items.extend([(user, WEST), (user, ASK), ('智能体', END), (speaker, EDIT)])
    if op == 'update-after':
        require(history(db, west) == [WEST, EXT, ASK, END], k)
    else:
        branch = east if op in ('east', 'remount-east', 'discard', 'repair') else west
        require(history(db, branch) == [s for _, s in items], (k, 'order', history(db, branch)))
    title = OTHER if op == 'new-title' else TITLE
    time = r'\d\d-\d\d' if chat else r'\d{4}-\d\d-\d\d \d\d:\d\d'
    normalized = re.sub('(?<= · )' + time, 'TIME', out['attempt'])
    require(normalized == doc(chat, title, items), (k, 'text', normalized))
    require(('gfm' in out) == (op in fences), k)
    if op in fences:
        md = out['gfm']
        fence, = md['fences']
        crosses = op in ('open', 'short', 'tilde', 'crlf')
        header = '## 我 ·' if chat else '**用户** ·'
        require('船次=7' in fence and all((part in fence) == crosses for part in [header, ASK, END]), (k, fence))
        delim = md['delim']
        require(len(delim) >= 3 and set(delim) == {'`'} and delim not in body and
                md['control'] == [f'{delim}text\n{body}\n{delim}'], (k, 'literal', md['control']))
        return 'absorbed' if crosses else 'separate'
    return op if op in ('write', 'shortened', 'close') else 'equal'


def verify(cases, rows, fences):
    from collections import Counter
    from copy import deepcopy
    results = [(c['entry'], c['op'], check(c, r, fences)) for c, r in zip(cases, rows, strict=True)]
    pairs = {c['id']: (c, r) for c, r in zip(cases, rows, strict=True)}
    require(len(pairs) == len(cases), 'duplicate')

    def observation(row):
        return next(f['view'] for f in row['frames'] if f['stage'] == 'out')

    for entry in ('chat', 'list'):
        def readback(op):
            data = bytes.fromhex(observation(pairs[entry + '-' + op][1])['hex']).decode()
            # Preserve individual message clocks. Remove only the list export clock.
            return re.sub(r'(?m)^> 导出自 RoleplayAI · .*? · 共', '> 共', data)

        require(readback('base') == readback('same') == readback('partial') == readback('close') and
                (readback('base') == readback('rename')) == (entry == 'chat') and
                readback('collision') == readback('collision-agent'), (entry, 'same bytes'))
        print(entry, dict(Counter(v for a, b, v in results if a == entry)))
    wrong = [
        ('chat-stream', lambda r, v: r['frames'][0]['view'].update(speech=OLD)),
        ('chat-between-edit', lambda r, v: r['frames'][2]['db']['conversations'][0].update(title=TITLE)),
        ('list-remount', lambda r, v: r['frames'][1]['view'].update(pending=True)),
        ('list-collision', lambda r, v: v.update(attempt=v['attempt'].replace('林舟', '值班员'),
                                                hex=v['attempt'].replace('林舟', '值班员').encode().hex())),
        ('chat-update', lambda r, v: next(m for m in r['frames'][0]['db']['message_versions']
                                          if m['id'] == v['original']).update(createdAt=1)),
        ('list-repair', lambda r, v: v.update(trace=[])),
        ('chat-clear-open', lambda r, v: v.update(separate=False)),
        ('list-close', lambda r, v: v['io'].append('closed:main')),
        ('chat-shortened', lambda r, v: v.update(hex=v['attempt'].encode().hex())),
        ('list-open', lambda r, v: v['gfm'].update(fences=[fences['open']])),
        ('chat-short', lambda r, v: v['gfm'].update(delim='```')),
    ]
    for key, change in wrong:
        case, row = deepcopy(pairs[key])
        change(row, observation(row))
        try:
            check(case, row, fences)
        except ValueError:
            continue
        raise ValueError(('false positive', key))
    observed = [observation(r) for r in rows]
    print(sum(bool(v['io']) for v in observed), 'open attempts,', sum(bool(v['attempt']) for v in observed),
          'writes,', sum(bool(v['hex']) and v['attempt'].encode().hex() == v['hex'] for v in observed),
          'matching readbacks including close errors,', len(wrong), 'negative controls rejected')
    print(len(results), 'paths,', sum(len(r['frames']) for r in rows), 'frames,',
          sum(len(r['calls']) for r in rows), 'intercepted regeneration requests')
