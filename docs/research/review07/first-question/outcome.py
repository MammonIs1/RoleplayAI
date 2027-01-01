"""Describe this revision, not requirements to preserve regressions after a fix."""
from collections import Counter
from oracle import require


def text(db):
    pins = sorted(db.get('branch_messages', []), key=lambda p: p['position'])
    rows = []
    for i, pin in enumerate(pins, 1):
        message, = [m for m in db['messages'] if pin['messageId'] == m['id']]
        version, = [v for v in db['message_versions'] if pin['versionId'] == v['id']]
        conv, = db['conversations']
        require(pin['position'] == i and not pin['deleted'] and pin['branchId'] == conv['activeBranchId'] and
                message['id'] == version['messageId'] and message['conversationId'] == conv['id'], 'broken join')
        rows.append((message['speakerType'], version['content']))
    return rows


def only_this_question(results):
    """A separate product question. Assume no earlier text, alternate or title was requested."""
    reasons = Counter()
    for row in results:
        frames = row['frames']
        for old, new in zip(frames, frames[1:]):
            calls = row['calls'][old['calls']:new['calls']]
            if not calls:
                continue
            view = old['view']['chat']
            config, = [m for m in old['db']['model_configs'] if m['id'] == view['selected']]
            provider, = [p for p in old['db']['providers'] if p['id'] == config['providerId']]
            if new['stage'] == 'retry':
                question, = view['rows']  # exactly one stored question in this narrow experiment
            else:
                require(new['stage'] == 'send' and view['input'], 'not a new question')
                question = view['input']
            reply, = [w for w in calls if w['body'].get('stream')]
            mismatch = []
            if reply['body']['messages'] != [dict(role='user', content=question)]:
                mismatch.append('history')
            if 'https://' + reply['host'] != provider['baseUrl'] or reply['body']['model'] != config['model']:
                mismatch.append('recipient')
            if len(calls) != 1:
                mismatch.append('purpose')
            reasons['+'.join(mismatch) or 'exact'] += 1
    require(reasons == dict(exact=6, history=6, recipient=2, purpose=1, **{'history+purpose': 2}), reasons)
    print('only-this-question', sorted(reasons.items()))


def assess(cases, results):
    answer = '查过了。'
    error = '未配置模型：点右上角芯片选择模型后再发送'
    unavailable = '模型配置不可用（供应商已停用或密钥缺失）'
    not_saved = '消息未保存，请检查内容后重新发送。'
    label = '初校 · 甲站'
    picked = '未配置模型'
    title = '演出时间'
    none = {'cancel-create', 'archived', 'filter', 'twins', 'branch-fault', 'cancel-setup', 'provider-only',
            'retain', 'retained-close', 'no-restoration', 'stored-alone', 'disabled', 'write-fault', 'stopped-alone'}
    extra = {'default-title', 'title-remount', 'default-first'}
    other = {'retained-other', 'stored-return', 'stored-cold', 'default-title', 'title-remount', 'stopped'}
    twice = {'retained-retype', 'stored-retype'}
    alternate = {'fallback', 'default-fallback'}
    counters = Counter()
    names = set()
    for c, row in zip(cases, results, strict=True):
        k = c['id']
        a, b = c['first'], c['other']
        expected = [a, b] if k in other else [a, a] if k in twice else [a]
        target = 'b' if k in alternate else 'a'
        require(k not in names and k == row['id'] and not c['initial'] and not row['initial'], k)
        names.add(k)
        frames = row['frames']
        stages = [f['stage'] for f in frames]
        require([s for s in stages if s not in ('failed', 'created', 'typed', 'away', 'edited')] == c['steps'], k)
        final = row['final']
        require(final == frames[-1]['db'] and frames[-1]['calls'] == len(row['calls']), k)
        require(not set(final).difference({'conversations', 'branches', 'messages', 'message_versions', 'branch_messages',
                                          'providers', 'model_configs', 'generation_stats'}), k)
        ready = row['readiness']
        if k == 'cancel-create':
            require(not ready and not final and not row['calls'], k)
            print(k, 'no creation')
            continue
        failed = k == 'branch-fault'
        require(ready[:2] == [[1, 0, 0, True], [1, int(not failed), 0, not failed]], k)
        creation = frames[stages.index('created')]
        created = creation['db']['conversations']
        for conv in created:
            matches = [branch for branch in final.get('branches', []) if branch['id'] == conv['activeBranchId']
                       and branch['conversationId'] == conv['id'] and branch['isMain']]
            require(len(matches) == int(not failed) and not conv['archived'] and not conv['modelConfigId'], k)
        if k in ('archived', 'filter', 'twins'):
            n = 2 if k == 'twins' else 1
            require(len(created) == n and len({x['id'] for x in created}) == n and
                    creation['view']['list'] == (['新对话'] * 2 if n == 2 else []) and not row['calls'], k)
            print(k, 'created', n, 'visible', creation['view']['list'])
            continue
        require(len(created) == 1 and creation['view']['list'] == [c['title'] or '新对话'], k)
        if failed:
            require(stages[0] == 'failed' and not frames[0]['view']['list'] and frames[0]['db'] == creation['db'], k)
        before = creation
        for frame in frames[stages.index('typed'):]:
            s, view, db = frame['stage'], frame['view'], frame['db']
            v, prior = view['chat'], before['view']['chat']
            history = text(db)
            require(len(history) == len(db.get('messages', [])) == len(db.get('message_versions', [])), k)
            if s not in ('send', 'retry'):
                require(before['calls'] == frame['calls'], k + ': unexpected model call ' + s)
            if v:
                require(v['rows'] == [t for _, t in history] and v['main'] == (not failed) and
                        v['enabled'] == bool(v['input']) and v['selected'] == (db['conversations'][0]['modelConfigId'] or ''), k)
            if s == 'typed':
                require(v['input'] == a and v['toProviders'] and not v['options'] and not v['rows'] and
                        frame['reads'] == 1 and v['label'] == picked and frame['db'] == creation['db'], k)
            elif s in ('add', 'cancel', 'provider', 'off', 'backup', 'rename'):
                require(before['stage'] == ('edited' if s == 'rename' else 'away') and
                        before['reads'] == frame['reads'] and view['chatResumes'] == before['view']['chatResumes'] + 1 and
                        prior == v and before['db'] == db and v['input'] == a and not history, k)
                require(len(db.get('providers', [])) == {'cancel': 0, 'backup': 2}.get(s, 1), k)
                require(len(db.get('model_configs', [])) == {'cancel': 0, 'provider': 0, 'backup': 2}.get(s, 1), k)
                if s == 'rename':
                    require(v['label'] == label and db['model_configs'][0]['name'] == '终校', k)
                else:
                    require(not v['options'] and v['toProviders'], k)
                counters['retained'] += 1
            elif s == 'unselect':
                require(v['input'] == a and v['options'] == [label] and not v['selected'] and
                        frame['commits'] == before['commits'] + 1 and frame['reads'] == before['reads'] + 1, k)
            elif s in ('reopen', 'cold'):
                require(not v['error'] and not v['retry'] and label in v['options'] and
                        v['input'] == ('' if s == 'cold' or history else a) and db == before['db'], k)
            elif s == 'select':
                cfg, = [m for m in db['model_configs'] if m['id'] == v['selected']]
                provider, = [p for p in db['providers'] if p['id'] == cfg['providerId']]
                require(cfg['model'] == 'a' and provider['name'] == '甲站' and v['label'] == label and
                        bool(provider['enabled']) == (k not in alternate | {'disabled'}) and
                        v['error'] == prior['error'] and v['input'] == prior['input'] and history == text(before['db']), k)
                if history:
                    require(v['retry'] == (not k.startswith('stored-')), k)
            elif s == 'send' and not v['selected']:
                if failed or k == 'write-fault':
                    require(v['input'] == a and v['error'] == not_saved and not v['retry'] and db == creation['db'] and
                            v['toProviders'] and ['rollback'] in row['trace'], k)
                else:
                    require(v['error'] == error and v['retry'] and not v['input'] and not v['toProviders'] and
                            history == [('USER', a)] and bool(v['options']) == bool(db.get('model_configs')), k)
                require(frame['calls'] == 0, k)
            elif s == 'stop':
                require(not v['error'] and not v['retry'] and not v['input'] and history == [('USER', a)] and
                        not frame['calls'], k)
            elif s == 'close':
                require(db == before['db'] and not v['error'] and not v['retry'] and history == [('USER', a)], k)
            elif s in ('back', 'remount'):
                require(view['refreshes'] == int(s == 'back') and view['listResumes'] == 2 and
                        view['list'] == ([title] if s == 'back' else ['新对话']), k)
            before = frame
        last = frames[-1]['view']['chat']
        require(len(row['calls']) == int(k not in none) + int(k in extra), k)
        if k == 'disabled':
            require(last['error'] == unavailable and last['retry'] and last['label'] == label, k)
        if k == 'rename':
            require(last['label'] == '终校 · 甲站', k)
        if k == 'different-draft':
            require(last['input'] == b, k)
        if k not in none:
            require(text(final) == [('USER', t) for t in expected] + [('AGENT', answer)], k)
            stats, = final['generation_stats']
            require(stats['model'] == target and stats['providerName'] == ('甲站' if target == 'a' else '乙站'), k)
            require(sorted(bool(w['body'].get('stream')) for w in row['calls']) == ([False, True] if k in extra else [True]), k)
        for w in row['calls']:
            body = w['body']
            stream = bool(body.get('stream'))
            content = expected if stream else ['为下面的对话起一个不超过12个字的中文标题，只输出标题本身，不要引号和标点结尾：\n用户：' + expected[-1]]
            require(w['host'] == target + '.invalid' and body['model'] == target and
                    body['messages'] == [dict(role='user', content=t) for t in content] and
                    [t for r, t in text(w['seen']) if r == 'USER'] == expected, k)
            counters['answer' if stream else 'title'] += 1
        if k in extra:
            require(final['conversations'][0]['title'] == title and final['conversations'][0]['titleAuto'], k)
        print(k, 'history', ''.join({a: 'A', b: 'B', answer: 'R'}[t] for _, t in text(final)) or '-',
              'draft', {a: 'A', b: 'B', '': '-'}[last['input']] if last else 'closed',
              'body', target if row['calls'] else '-', '+title' if k in extra else '.')
    require((none | extra | other | twice | alternate) <= names and len(names) == 31, 'coverage')
    only_this_question(results)
    print('cases', len(names), 'retained returns', counters['retained'], 'answers', counters['answer'],
          'titles', counters['title'], 'frames', sum(len(r['frames']) for r in results))
