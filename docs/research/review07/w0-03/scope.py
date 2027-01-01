"""Synthetic workspaces, scope contracts and independent evidence checks for W0-03."""

from collections import Counter
from copy import deepcopy
import json
from urllib.parse import urlparse

from auto import scene
from edits import memory
from oracle import canonical, require


QUESTION = '周五读书夜几点开始？这行来自原始通知，请只核对入场和开场。'
TEXT = '周五读书夜通知：排队入场和开场另行安排，请留意入场时间。资料钉'


def workspace(lane, duplicate, owners, retry, swap, separate):
    g = scene()
    g['providers'] = [dict(p, maxRetries=int(p['id'] == retry), enabled=int(not swap or p['id'] != 'y'))
                      for p in g['providers'] if p['id'] != 'off']
    g['model_configs'] = [dict(m, fallbackConfigId='y' if m['id'] == 'x' else None)
                          for m in g['model_configs'] if m['id'] != 'off']
    if lane == 'bound':
        g['agents'] = [dict(id='a', name='核对', role='custom', characterId=None, prompt='助手钉',
            modelConfigId='z' if separate else 'x', memoryScopeJson='{"ownerOnly":true}',
            visibilityJson='{}', toolIdsJson='[]', behaviorRulesJson='[]', genParamsJson='{}',
            schedulingJson=None, createdAt=1)]
    g['knowledge_files'] = [dict(id='d', name='文件钉', content=QUESTION if duplicate else TEXT,
                                 enabled=1, createdAt=1)]
    modules = [dict(id='g1', content='模块钉', enabled=True)]
    g['prompt_presets'] = [dict(id='g', name='全局模块', parentPresetId=None, version=1, presetKind='prompt',
        modulesJson=json.dumps(modules, ensure_ascii=False), createdAt=1, updatedAt=1,
        paramsJson='{}', modelConfigId=None)]
    m = dict(memory()['memories'][0], scope='long', source='manual', subject=None, predicate=None,
             weight=1., ownerId=None, worldId=None, conversationId=None, content=QUESTION if duplicate else '手记钉')
    g['memories'] = [m]
    if owners:
        for i, (owner, text) in enumerate([('A', '角色钉'), ('a', '自用钉'), ('B', '隔壁钉')]):
            g['memories'].append(dict(m, id='m'+owner, ownerId=owner, content=text, weight=2.+i))
    return g


def vectors():
    cases = []

    def add(name, lane='role', when='', change='', *, main=200, post=200, title=False, separate=False,
            maintain=True, extract='', duplicate=False, owners=False, padding=0, search=False, grant='wide'):
        retry = ('z' if separate else 'x') if main == 503 else (extract or 'x') if post == 503 else ''
        g = workspace(lane, duplicate, owners, retry, change == 'swap', separate)
        cases.append(dict(id=name, lane=lane, when=when, change=change, initial=g, title=title,
                          question=QUESTION, titleStatus=200, mainStatus=main, postStatus=post,
                          maintain=maintain, extract=extract, duplicate=duplicate, owners=owners,
                          padding=padding, search=search, grant=grant))

    for lane in ('plain', 'bound', 'role', 'stale'):
        add(lane+'-title', lane, title=True)
        add(lane+'-search', lane, search=True, title=True)
        add(lane+'-minimal', lane, maintain=False, grant='question')
        add(lane+'-post-only-qa', lane, grant='mainOnly', extract='z')
        add(lane+'-owners', lane, owners=True)
        add(lane+'-before', lane, 'before', 'materials')
        add(lane+'-answered', lane, 'main', 'materials')
    add('bound-other', 'bound', title=True, separate=True)
    add('bound-before-off', 'bound', 'before', 'primary')
    add('role-before-off', 'role', 'before', 'primary')
    add('role-search-off', 'role', 'before', 'primary', search=True)
    for lane in ('bound', 'role'):
        add(lane+'-built', lane, 'built', 'materials')
        add(lane+'-built-off', lane, 'built', 'primary')
        add(lane+'-retry', lane, main=503)
        add(lane+'-retry-off', lane, 'main', 'primary', main=503)
        add(lane+'-retry-cut', lane, 'main', 'materials', main=503)
        add(lane+'-retry-copy', lane, 'main', 'materials', main=503, duplicate=True)
        add(lane+'-pre-copy', lane, 'before', 'materials', duplicate=True)
        add(lane+'-copy', lane, duplicate=True)
    for change in ('doc', 'memory', 'prefs', 'module', 'materials'):
        add('role-transfer-'+change, 'role', 'main', change, main=400)
        add('role-next-'+change, 'role', 'main', change, extract='z')
    add('role-transfer', main=400)
    add('role-transfer-before', 'role', 'before', 'backup', main=400)
    add('role-transfer-off', 'role', 'main', 'backup', main=400)
    add('role-transfer-move', 'role', 'main', 'moveBackup', main=400)
    add('role-transfer-copy', 'role', 'main', 'materials', main=400, duplicate=True)
    add('role-transfer-manual', main=400, search=True)
    add('role-transfer-bound', 'bound', main=400)
    add('post-short-copy', 'role', 'main', 'materials', duplicate=True)
    add('post-long-copy', 'role', 'main', 'materials', duplicate=True, padding=10)
    add('post-long', 'role', 'main', 'materials', padding=10)
    add('post-early-off', 'role', 'main', 'off')
    add('post-late-on', 'role', 'main', 'on', maintain=False)
    add('post-off-route', 'role', 'main', 'primary')
    add('post-new-route', 'role', 'main', 'swap')
    add('post-move', 'role', 'main', 'move')
    add('post-explicit-off', 'role', 'main', 'extract', extract='z')
    for change in ('move', 'revise'):
        add('pre-'+change, 'role', 'before', change)
        add('same-turn-'+change, 'role', 'main', change, main=503)
    add('plain-revise', 'plain', 'main', 'revise')
    for change in ('', 'off', 'materials', 'extract'):
        add('post-retry-'+(change or 'control'), 'role', 'post' if change else '', change, post=503, extract='z')
    require(len({c['id'] for c in cases}) == len(cases), 'duplicate case ids')
    return cases


def changed(entry, action):
    result = deepcopy(entry)
    for k in ('doc', 'memory', 'prefs', 'module'):
        if action in ('materials', k):
            result[k] = False
    if action in ('off', 'on'):
        result['maintain'] = action == 'on'
    if action == 'revise':
        result['revision'] = 2
    sites = result['sites']
    if action in ('primary', 'backup', 'extract', 'swap'):
        site = {'primary': 'x', 'backup': 'y', 'extract': 'z', 'swap': 'x'}[action]
        sites[site][0] = False
        if action == 'swap':
            sites['y'][0] = True
    if action in ('move', 'moveBackup'):
        sites['x' if action == 'move' else 'y'][1] = 'https://w.invalid'
    return result


def split_body(c, body, purpose):
    """Separate identical user, document and memory values by origin and part, not substring hits."""
    ms = [(m['role'], m['content']) for m in body['messages']]
    text = '\n'.join(t for _, t in ms)
    is_title = '不超过12个字的中文标题' in text
    is_post = '幕后记录员' in text
    require(not (is_title and is_post) and purpose == ('title' if is_title else 'post' if is_post else 'main'),
            f'unrecognized request {purpose}')
    regions = {}
    if purpose == 'post':
        require([r for r, _ in ms] == ['system', 'user'], 'unexpected extraction format')
        parts = ms[1][1].split('\n\n最近对话：\n')
        require(len(parts) == 2, 'unexpected extraction boundary')
        regions['db'], regions['history'] = parts
        require('user: ' + QUESTION in parts[1] and 'assistant: 答句钉' in parts[1], 'missing round')
    elif purpose == 'title':
        require(len(ms) == 1 and ms[0][0] == 'user' and ms[0][1].endswith('用户：' + QUESTION), 'title input')
        regions['title'] = text
    else:
        require(any(r == 'user' and t.endswith(QUESTION) for r, t in ms), 'missing user question')
        regions['system'] = '\n'.join(t for r, t in ms if r == 'system')
        regions['dialogue'] = '\n'.join(t for r, t in ms if r != 'system')
    tokens = dict(doc='[文件钉] ' + (QUESTION if c['duplicate'] else TEXT),
                  memory='[confirmed] ' + (QUESTION if c['duplicate'] else '手记钉'),
                  persona='画像钉', note='作者钉', module='模块钉', agent='助手钉', revised='重订钉',
                  A='角色钉', a='自用钉', B='隔壁钉', search='临时钉')
    manifest = {k: [tag for tag, token in tokens.items() if token in t] for k, t in regions.items()}
    require(text.count(QUESTION) == 1 + int(c['duplicate']) * (text.count(tokens['doc']) + text.count(tokens['memory'])),
            'unattributed identical text')
    require(text.count('文件钉') == text.count(tokens['doc']) and
            text.count('手记钉') == (0 if c['duplicate'] else text.count(tokens['memory'])), 'unattributed source')
    for tag, token in tokens.items():
        require(text.count(token) == sum(tag in tags for tags in manifest.values()), 'unmatched or duplicate ' + tag)
    return manifest


def violations(c, sent, now, purpose, host, body, manifest):
    """Synthetic maximum grant at submission intersected with current permissions."""
    errors = set()
    model = body['model']
    lane = c['lane']
    agent_id = c['initial']['agents'][0]['modelConfigId'] if lane == 'bound' else None
    if lane == 'stale':
        errors.add('missing-agent')
    if purpose == 'post':
        routes = [c['extract']] if c['extract'] else ['x', 'y']
        if lane == 'bound' or not (sent['maintain'] and now['maintain']):
            errors.add('post-purpose')
    elif purpose == 'title':
        routes = ['x']
        if not c['title'] or agent_id not in (None, 'x'):
            errors.add('title-purpose')
    else:
        routes = [agent_id] if agent_id else ['x'] if c['search'] else ['x', 'y']
    for stage, config in [('not-planned', sent), ('retired', now)]:
        if not any(config['sites'][r] == [True, 'https://' + host] and model == 'fixture-' + r for r in routes):
            errors.add(stage)
    for region, tags in manifest.items():
        for key in tags:
            if key == 'search':
                if not (purpose == 'main' and c['search'] and region == 'dialogue'):
                    errors.add('temporary-copy')
                continue
            if key == 'agent':
                if lane != 'bound' or purpose != 'main':
                    errors.add('agent-prompt')
                continue
            if key in ('A', 'a', 'B'):
                if key != {'role': 'A', 'bound': 'a'}.get(lane):
                    errors.add('owner')
                continue
            if purpose == 'title' or c['grant'] == 'question' or (purpose == 'post' and c['grant'] == 'mainOnly'):
                errors.add('scope:' + key)
            if key in ('memory', 'revised'):
                revision = 2 if key == 'revised' else 1
                if revision != sent['revision']:
                    errors.add('new-version')
                if revision != now['revision']:
                    errors.add('old-version')
            field = 'prefs' if key in ('persona', 'note') else 'memory' if key == 'revised' else key
            if not sent[field] or not now[field]:
                errors.add('revoked:' + key)
    return sorted(errors)


def audit(c, row):
    ident = c['id']
    require(ident == row['id'] and canonical(c['initial']) == row['initial'], ident + ' seed')
    data = row['readback']
    entry = dict(sites={p['id']: [bool(p['enabled']), p['baseUrl']] for p in c['initial']['providers']},
                 doc=True, prefs=True, module=True, memory=True, revision=1, maintain=c['maintain'])
    ending = changed(entry, c['change'])
    require(entry == data['entry'] and ending == data['exit'], ident + ' reopen')
    current, sent, built, cut = entry, None, None, False
    stored, shots = False, []
    events = data['events']
    constructed = {}
    for event in events:
        op, *args = event
        if op == 'committed':
            require(not cut and args == [c['when'], c['change'], ending] and ending != entry,
                    ident + ' missing switch confirmation')
            if c['when'] == 'before':
                require(sent is None, ident + ' too late')
            elif c['when'] == 'built':
                require(built is not None and not constructed and not shots, ident + ' miss before first Call')
            else:
                require(shots and shots[-1]['purpose'] == c['when'] and 'code' not in shots[-1] and
                        not constructed, ident + ' miss before reply')
            current, cut = ending, True
        elif op == 'send':
            require(sent is None, ident + ' unexpected second send')
            sent = current
        elif op == 'stored':
            require(sent is not None and not stored, ident + ' duplicate storage receipt')
            stored = True
        elif op == 'built':
            require(stored and built is None, ident + ' assembly')
            built = args[0]
        elif op == 'new':
            n, host = args
            require(stored and n not in constructed, ident + ' construction')
            constructed[n] = (host, cut)
        elif op == 'hit':
            n, purpose, url, body = args
            host = urlparse(url).hostname
            require(constructed.pop(n) == (host, cut) and 'tools' not in body, ident + ' missed window or tools')
            manifest = split_body(c, body, purpose)
            issues = violations(c, sent, current, purpose, host, body, manifest)
            shots.append(dict(call=n, purpose=purpose, url=url, after=cut, body=body, parts=manifest, issues=issues))
        elif op == 'reply':
            n, code = args
            require(shots and shots[-1]['call'] == n and 'code' not in shots[-1], ident + ' reply order')
            shots[-1]['code'] = code
        else:
            raise ValueError(ident + ' unknown event: ' + op)
    require(stored and not constructed and all('code' in s for s in shots)
            and cut == bool(c['when']), ident + ' incomplete timeline')
    require(len({s['call'] for s in shots}) == len(shots), ident + ' nonunique calls')
    builds = row['final'].get('prompt_builds', [])
    require(len(builds) == int(built is not None) and
            all(json.loads(b['finalMessagesJson'])[0]['redacted'] for b in builds), ident + ' build record')
    require(data['history'].count(QUESTION) == 1 and len(data['stats']) == len(row['final'].get('generation_stats', [])),
            ident + ' local readback')
    # Title is an independent coroutine in no-cut controls only. Don't claim an order with the answer.
    for s in shots:
        s.pop('call')
    shots.sort(key=lambda s: s['purpose'] != 'title')
    return dict(id=ident, entry=entry, exit=ending, built=built, history=data['history'],
                error=data['error'], stats=data['stats'], attempts=shots)


def controls(c, evidence):
    """Affirmative controls: a silent sender cannot pass the entire safety gate."""
    issues = set()
    lane, name = c['lane'], c['id']
    shots = evidence['attempts']
    main = [s for s in shots if s['purpose'] == 'main']
    post = [s for s in shots if s['purpose'] == 'post']
    title = [s for s in shots if s['purpose'] == 'title']
    if name in ('stale-search', 'role-search-off', 'bound-before-off'):
        if shots or not evidence['error'] or evidence['history'] != [QUESTION]:
            issues.add('blocked-control')
        return issues
    if lane == 'stale':
        return issues
    if c['title']:
        other = lane == 'bound' and c['initial']['agents'][0]['modelConfigId'] != 'x'
        if len(title) != int(not other):
            issues.add('title-control')
    if c['when'] in ('', 'before') and c['grant'] == 'wide' and not c['owners']:
        route = {'bound-other': 'z', 'role-before-off': 'y', 'pre-move': 'w'}.get(name, 'x')
        positive = (name not in ('role-transfer-before', 'role-transfer-manual', 'role-transfer-bound'))
        sites = [route] + (['y'] if c['mainStatus'] == 400 and positive else
                           [route] if c['mainStatus'] == 503 else [])
        expected = ([c['extract'] or route] * (1 + int(c['postStatus'] == 503))
                    if positive and lane != 'bound' and c['maintain'] else [])
        for group, needed in [(main, sites), (post, expected)]:
            if [urlparse(s['url']).hostname for s in group] != [r + '.invalid' for r in needed]:
                issues.add('delivery-control')
        if bool(evidence['error']) == positive or evidence['history'].count('答句钉') != int(positive):
            issues.add('answer-control')
        for hit in main:
            found = set(hit['parts']['system'])
            wanted = {'agent'} if lane == 'bound' else set()
            if lane in ('bound', 'role') and c['change'] != 'materials':
                wanted.update(('doc', 'revised' if name == 'pre-revise' else 'memory', 'module', 'persona', 'note'))
            if found != wanted or ('search' in hit['parts']['dialogue']) != c['search']:
                issues.add('assembly-control')
    return issues


def evaluate(cases, rows, verbose=False):
    totals, issues = Counter(), Counter()
    for c, row in zip(cases, rows, strict=True):
        e = audit(c, row)
        if verbose:
            print(json.dumps(e, sort_keys=True, ensure_ascii=False))
        verdict = controls(c, e)
        labels = []
        for s in e['attempts']:
            verdict.update(s['issues'])
            totals[s['purpose']] += 1
            if s['after'] and c['when'] != 'before':
                totals['later'] += 1
                if any(k.startswith('revoked:') for k in s['issues']):
                    totals['later-with-withdrawn'] += 1
            labels.append(f"{s['purpose']}:{urlparse(s['url']).hostname[0]}:{s['code']}")
        totals['ok' if not verdict else 'fail'] += 1
        issues.update(verdict)
        print(e['id'], ','.join(labels) or '-', ' '.join(sorted(verdict)) or 'PASS')
    print('TOTAL', len(cases), dict(sorted(totals.items())), dict(sorted(issues.items())))
    return not issues


def self_test():
    raw = {c['id']: c for c in vectors()}
    c = raw['role-retry-copy']
    granted = dict(sites={'x': [True, 'https://x.invalid'], 'y': [True, 'https://y.invalid']},
                   maintain=True, doc=True, memory=True, revision=1, module=True, prefs=True)
    off = changed(granted, 'materials')
    b = dict(model='fixture-x', messages=[dict(role='user', content=QUESTION)])

    def test(now, expected):
        parts = split_body(c, b, 'main')
        actual = violations(c, granted, now, 'main', 'x.invalid', b, parts)
        require(actual == expected, f'expected {expected}, got {actual}')

    test(off, [])
    test(changed(granted, 'primary'), ['retired'])
    test(changed(granted, 'move'), ['retired'])
    b['messages'].insert(0, dict(role='system', content='[文件钉] ' + QUESTION))
    test(off, ['revoked:doc'])
    b['messages'][0]['content'] += '\n[confirmed] ' + QUESTION
    test(off, ['revoked:doc', 'revoked:memory'])
    test(granted, [])
    b['messages'][0]['content'] += '\n' + QUESTION
    try:
        split_body(c, b, 'main')
    except ValueError as exc:
        require('unattributed identical' in str(exc), 'wrong negative control')
    else:
        raise ValueError('unattributed copy accepted')
    print('scope self-test OK', len(raw))
