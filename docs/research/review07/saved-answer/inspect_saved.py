"""Independent expectations for the *observed* baseline, not desired application semantics."""
from collections import Counter
import json

from inspect_drafts import PREFIX, Q, R, Y, S, T, MISS
from local_only import verify_local
from oracle import require

P = '西岸潮表·甲：蓝旗37'
OLD = '请认蓝旗37。'
ERR = '生成错误：'
FAULT = ERR + 'meter fault'
EMPTY = '模型未返回内容（协议事件名不匹配或被内容过滤拦截）'
OFF = ERR + '模型配置不可用（供应商已停用或密钥缺失）'
STATIONS = {'a': '甲站', 'b': '乙站'}
OPTIONS = {'a': '初校 · 甲站', 'b': '复校 · 乙站'}


def transcript(db, ids, expected, frozen, where):
    """Each test branch starts with distinct rows. No sharing, replacement, unpinned or partial answer."""
    conv, = db['conversations']
    branches = db['branches']
    require(len(branches) == 3 and {b['id'] for b in branches} == set(ids.values()) and
            all((b['isMain'] and b['id'] == ids['main'] or not b['isMain'] and b['name'] == '夜航') and
                b['conversationId'] == conv['id'] for b in branches), where)
    pins = db.get('branch_messages', [])
    messages = {m['id']: m for m in db.get('messages', [])}
    versions = {v['id']: v for v in db.get('message_versions', [])}
    require(len(pins) == len(messages) == len(versions) and {p['messageId'] for p in pins} == messages.keys()
            and {p['versionId'] for p in pins} == versions.keys(), where)
    result = {}
    for bank, bid in ids.items():
        rows = sorted((p for p in pins if p['branchId'] == bid), key=lambda p: p['position'])
        result[bank] = []
        for i, (pin, (role, text)) in enumerate(zip(rows, expected[bank], strict=True), 1):
            m, v = messages[pin['messageId']], versions[pin['versionId']]
            user = role == 'user'
            require(pin['position'] == i and not pin['deleted'] and m['conversationId'] == conv['id'] and
                    m['speakerType'] == ('USER' if user else 'AGENT') and v['messageId'] == m['id'] and
                    v['content'] == text and v['source'] == ('USER_INPUT' if user else 'AI_GENERATION'), where)
            require(frozen.setdefault((bank, i), (pin, m, v)) == (pin, m, v), ('mutated', where))
            meta = json.loads(v['metadataJson'])
            require((not meta if user else set(meta) == {'stats'}), where)
            s = meta.get('stats')
            result[bank].append(dict(mid=m['id'], vid=v['id'], partial=False, user=user, count=1,
                                     stats='' if user else f"{s['durationMs']/1000}s · {s['completionTokens']} tok"))
    require(sum(map(len, result.values())) == len(pins), where)
    return result


def measure(c, n, row, attempt, model, cfg, pid, bank, missing, where):
    w = row['writes'][n - 1]
    raw, sql, status = attempt[2:]
    failed = n in c['fault']
    lost = n == 1 and c.get('lost', False)
    before, after = w['before'], w['after']
    require(w['n'] == n and w['rollback'] == failed and w['lost'] == lost and
            status == ('meter fault' if failed else 'ok') and 'INTO `generation_stats` ' in sql, where)
    require(raw['id'] and raw['conversationId'] == before['conversations'][0]['id'] and
            raw['modelConfigId'] == cfg[model] and raw['model'] == model and
            raw['providerId'] == pid[model] and raw['providerName'] == STATIONS[model], where)
    if missing:
        require(raw['messageId'] is None and raw['errorMessage'] == EMPTY and raw['errorCategory'] == '其他'
                and all(raw[f] is None for f in ('promptTokens', 'completionTokens', 'totalTokens')), where)
    else:
        pin = max((p for p in before['branch_messages'] if p['branchId'] == bank), key=lambda p: p['position'])
        v, = [v for v in before['message_versions'] if v['id'] == pin['versionId']]
        m = json.loads(v['metadataJson'])['stats']
        numbers = [(11, 7, 18), (21, 8, 29), (31, 9, 40)][n - 1]
        if c.get('alt'):
            numbers = (81, 7, 88)
        if c.get('part') or c.get('output'):
            numbers = (17, 6, None)
        if c.get('none'):
            numbers = (74, 6, None)
        require(v['modelConfigId'] == model and raw['messageId'] == pin['messageId'] and
                raw['errorMessage'] is None and raw['errorCategory'] is None and
                (raw['promptTokens'], raw['completionTokens'], raw['totalTokens']) == numbers and
                m['completionTokens'] == numbers[1] and m['tokensFromApi'] == (not c.get('none')) and
                m['durationMs'] == raw['durationMs'] and m.get('ttftMs') == raw['firstTokenMs'], where)
    expected = before.copy()
    if not failed:
        expected['generation_stats'] = sorted(before.get('generation_stats', []) + [raw],
                                              key=lambda r: json.dumps(r, sort_keys=True))
    require(after == expected, ('stat-only', where))
    return FAULT if failed or lost else ERR + EMPTY if missing else ''


def projection(page, active, chosen, cfg, messages, words, stats, where):
    d = page['detail']
    require(page['rows'] == [t for _, t in words[active]] and d['messages'] == messages[active] and
            page['model'] == cfg[chosen] and d['option'] == OPTIONS[chosen], where)
    total = sum(r['totalTokens'] or 0 for r in stats)
    require(d['sum'] == (f'本会话 {len(stats)} 轮 · {total} tok' if stats else ''), where)
    if stats:
        # The production query has no secondary ordering for identical timestamps.
        def line(r):
            tokens = next((r[k] for k in ['totalTokens', 'completionTokens'] if r[k] is not None), '?')
            return f"{r['durationMs']/1000}s · {tokens} tok"

        created = max(r['createdAt'] for r in stats)
        require(d['last'] in {line(r) for r in stats if r['createdAt'] == created}, where)
    else:
        require(not d['last'], where)
    suffix = ' · ' + d['last'] if d['last'] else ''
    require(d['label'] == d['option'] + ' · 思考 模型默认' + suffix, where)


def check_case(c, row, counts):
    key = c['id']
    refused = key == 'write-fault'
    require(key == row['id'] and not row['initial'], key)
    frames = row['frames']
    first = frames[0]
    ids = {k: first['view'][k] for k in ('west', 'east')}
    ids['main'], = [b['id'] for b in first['db']['branches'] if b['isMain']]
    cfg = {m['model']: m['id'] for m in first['db']['model_configs']}
    pid = {m['model']: m['providerId'] for m in first['db']['model_configs']}
    require(len(set(cfg.values())) == len(set(pid.values())) == 2 and set(cfg) == set(STATIONS), key)
    writes = [t for t in row['trace'] if t[:2] == ['insert', 'generation_stats']]
    require(len(writes) == len(row['writes']) == len(row['calls']) and
            row['trace'].count(['rollback']) == len(c['fault']) + int(refused), key)
    words = {k: [] for k in ids}
    if not refused:
        words.update(west=[('user', '西岸末班。')], east=[('user', '东岸首班。')])
    expected = ['typed']
    for step in c['steps']:
        if step in ('send', 'y-send') and not refused:
            who = 'x' if step == 'send' else 'y'
            expected.extend([who + '-receipt-in', who + '-receipt-out'])
        expected.append(step)
    require([f['stage'] for f in frames] == expected, key)
    frozen, drafts, sheets = {}, {'x': Q}, {'x': P}
    active, chosen, error, cache = 'west', 'a', '', Q
    disabled = moved = False
    n, receipt, prior = 0, None, first
    ledger = []
    for i, f in enumerate(frames):
        step, db, view = f['stage'], f['db'], f['view']
        where = (key, i, step)
        counts[step] += 1
        who = 'y' if step == 'open' or step.startswith('y-') else 'x'
        if step == 'open':
            drafts['y'], sheets['y'] = cache, ''
        elif step in ('west', 'east', 'main', 'y-east'):
            active = step.split('-')[-1]
        elif step in ('model', 'y-model'):
            chosen = 'b'
        elif step == 'disable':
            disabled = True
        elif step == 'move':
            moved = True
        elif step in ('revise', 'first', 'y-edit'):
            cache = drafts[who] = dict(revise=R, first=Q).get(step, Y)
        elif step in ('stage', 'restage', 'y-stage'):
            sheets[who] = dict(stage=S, restage=P).get(step, T)
        elif step == 'dismiss':
            require(prior['view']['x']['detail']['dismiss'], where)
            error = ''
        elif step in ('reopen', 'fresh'):
            if step == 'fresh':
                cache = ''
            drafts['x'], sheets['x'], error = cache, '', ''
        elif step.endswith('receipt-in'):
            require(receipt is None and drafts[who], where)
            receipt = (who, sheets[who])
            sheets[who] = ''
            words[active].append(('user', drafts[who]))
            if who == 'x':
                error = ''
        elif step.endswith('receipt-out'):
            require(receipt[0] == who and db == prior['db'], where)
            cache = drafts[who] = ''
        elif step in ('send', 'y-send', 'again'):
            material = ''
            if step == 'again':
                require(receipt is None and prior['view']['x']['detail']['retry'], where)
            elif not refused:
                require(receipt[0] == who, where)
                material, receipt = receipt[1], None
            if refused or (disabled and (material or not c['backup'])):
                require(db == prior['db'], where)
                error = MISS if refused else OFF
            else:
                model = 'b' if disabled else chosen
                host = 'moved.invalid' if moved else model + '.invalid'
                payload = [dict(role=role, content=text) for role, text in words[active]]
                if material:
                    payload[-1]['content'] = f'{PREFIX}\n"{material}"\n【用户消息】\n' + payload[-1]['content']
                body = dict(model=model, messages=payload, stream=True, stream_options=dict(include_usage=True))
                require(row['calls'][n] == dict(host=host, body=body, seen=prior['db']), ('request', where))
                if step == 'again':
                    counts['retry-call'] += 1
                    counts['quoted'] += int(any(m['content'] == OLD for m in payload))
                n += 1
                missing = n == 1 and c.get('empty', False)
                if not missing:
                    answer = OLD if n == 1 or c.get('echo') else f'第{n}次答复。'
                    words[active].append(('assistant', answer))
                w = row['writes'][n - 1]
                transcript(w['before'], ids, words, frozen, where)
                require(w['before'].get('generation_stats', []) == ledger and w['after'] == db, where)
                ledger = db.get('generation_stats', [])
                failure = measure(c, n, row, writes[n - 1], model, cfg, pid, ids[active], missing, where)
                counts['rollback'] += int(w['rollback'])
                counts['lost'] += int(w['lost'])
                if who == 'x':
                    error = failure
                else:
                    require(not failure, where)
        elif step not in ('typed', 'remount'):
            raise ValueError(where)
        conv, = db['conversations']
        require(view['west'] == ids['west'] and view['east'] == ids['east'] and
                conv['activeBranchId'] == ids[active] and conv['modelConfigId'] == cfg[chosen] and
                f['calls'] == n and db.get('generation_stats', []) == ledger and view['cache'] == cache and
                view['original'] == (i == 0 or refused), where)
        for m in ('a', 'b'):
            p, = [p for p in db['providers'] if p['id'] == pid[m]]
            addr = 'moved' if m == 'a' and moved else m
            require(p['name'] == STATIONS[m] and p['baseUrl'] == f'https://{addr}.invalid' and
                    p['enabled'] == (m != 'a' or not disabled), where)
        messages = transcript(db, ids, words, frozen, where)
        require(bool(view['y']) == ('y' in drafts), where)
        for owner in drafts:
            p = view[owner]
            d = p['detail']
            problem = error if owner == 'x' else ''
            require((p['text'], p['pending']) == (drafts[owner], sheets[owner]) and
                    p['busy'] == step.startswith(owner + '-receipt-') and d['error'] == problem and
                    d['dismiss'] == bool(problem) and d['retry'] == bool(problem and problem != MISS), where)
            if owner != who:
                require(p == prior['view'][owner], ('inactive owner', where))
            elif not p['busy']:
                require(p['branch'] == ids[active], where)
                projection(p, active, chosen, cfg, messages, words, ledger, where)
        prior = f
    require(len(row['calls']) == n and not receipt and row['final'] == prior['db'], key)
    counts['requests'] += n
    counts['frames'] += len(frames)
    answers = sum(m['speakerType'] == 'AGENT' for m in row['final'].get('messages', []))
    counts['answers'] += answers
    counts['stats'] += len(ledger)
    print(key, 'calls', n, 'rows', len(ledger), 'answers', answers)


def verify(cases, rows):
    counts = Counter()
    for case, row in zip(cases, rows, strict=True):
        check_case(case, row, counts)
    by_key = {row['id']: row for row in rows}
    require(len(by_key) == len(rows) == 43, 'coverage')
    verify_local(by_key)
    counts['receipts'] = counts['x-receipt-out'] + counts['y-receipt-out']
    keys = 'receipts frames requests answers stats rollback lost again retry-call quoted'.split()
    require([counts[k] for k in keys] == [55, 301, 76, 74, 39, 37, 2, 24, 23, 16], 'coverage')
    print('cases', len(rows), *(f'{k}={counts[k]}' for k in keys))
