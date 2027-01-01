"""Reconstruct each actor from evidence at each boundary. These are observations, not release criteria."""
from collections import Counter
from copy import deepcopy
import json

from oracle import require
from outcome import text

ASK = '下一班船呢？'
ANSWER = '天亮再走。'
GREETING = dict(N='只见信封。', S='只见信封。', C='我来掌灯。')
PART = dict(N='北渡旅客', S='南市渡工', C='守灯人')
NAMES = dict(N='阿芜', S='阿芜', C='雪照')


def joined(db, detached=False):
    pairs = text(db)  # Checks position, branch, conversation and message-version links independently.
    pins = sorted(db.get('branch_messages', []), key=lambda p: p['position'])
    require(len(pairs) + int(detached) == len(db.get('messages', [])) == len(db.get('message_versions', [])), 'detached')
    if detached:
        msg, = [m for m in db['messages'] if m['id'] not in [p['messageId'] for p in pins]]
        ver, = [v for v in db['message_versions'] if v['messageId'] == msg['id']]
        require(msg['speakerId'] == 'N' and msg['speakerType'] == 'AGENT' and ver['content'] == GREETING['N']
                and ver['source'] == 'AI_GENERATION' and not ver['modelConfigId'], 'unexpected orphan')
    rows = []
    for p, (kind, value) in zip(pins, pairs, strict=True):
        m, = [r for r in db['messages'] if r['id'] == p['messageId']]
        v, = [r for r in db['message_versions'] if r['id'] == p['versionId']]
        require(v['source'] == ('USER_INPUT' if kind == 'USER' else 'AI_GENERATION'), 'source')
        rows.append((kind, m['speakerId'], value, v['modelConfigId'], v['id'],
                     bool(json.loads(v['metadataJson'] or '{}').get('partial'))))
    return rows


def check(c, row):
    key, entry, change = c['id'], c['entry'], c['change']
    frames = {f['stage']: f for f in row['frames']}
    view = {s: f['view'] for s, f in frames.items()}
    calls = row['calls']
    final = row['final']
    require(not row['initial'] and key == row['id'] and len(frames) == len(row['frames']) and
            all(f['calls'] == len(calls) for f in row['frames'][-2:]), key)
    choices = [[i, NAMES[i]] for i in 'CSN']
    require(view['dialog']['choices'] == choices, key)
    if entry == 'cancel':
        require(not calls and not final.get('conversations') and list(frames) == ['dialog'] and
                view['dialog']['selected'] == ['N'], key)
        return 'cancel'

    new = entry == 'new'
    hidden = entry.startswith('hidden')
    cast = dict(NSnN='SN').get(c['picks'], c['picks'])
    initial = list(cast) if new or hidden else []
    require(view['dialog']['selected'] == initial and view['dialog']['visible'] == new and
            view['entry']['cast'] == initial and not view['entry']['model'] and not view['entry']['chips'], key)
    chips = [[i, f'和 {name} 开始'] for i, name in choices]
    require(view['model']['chips'] == ([] if initial else chips), key)
    if entry in ('double', 'twice', 'late', 'between'):
        require(view['readEmpty']['chips'] == chips and not joined(frames['readEmpty']['db']) and
                json.loads(frames['readEmpty']['db']['conversations'][0]['characterIdsJson']) == ['N'], key)
    if entry in ('double', 'twice'):
        cast = 'C' if entry == 'double' else 'N'
        require([t[1] for t in joined(frames['second']['db'])] == [cast], key)
    mode = c['switch'] or ('ROLEPLAY' if new or entry == 'hiddenRP' else 'CHAT')
    who = cast[:1]
    lead = who if mode == 'ROLEPLAY' and change != 'missing' else ''
    greeting = {'double': 'NC', 'twice': 'NN', 'late': ''}.get(entry, '' if hidden or change == 'silent' else who)
    before = '' if entry == 'between' else greeting
    done = c['answer'] == 'whole'
    post = c['extract'] and done
    full = '天亮' if c['answer'] == 'cut' else ANSWER
    conv, = final['conversations']
    conf = {m['model']: m['id'] for m in final['model_configs']}
    require(conv['mode'] == mode and json.loads(conv['characterIdsJson']) == list(cast) and
            conv['modelConfigId'] == view['model']['model'] == conf['a'] and
            all(r['modelConfigId'] == conf['b'] for r in final['characters']), key)
    require(view['list'] == dict(title='夜航', letter='夜', label='普通聊天' if mode == 'CHAT' else '角色扮演',
                                 cast=list(cast)), key)
    require(final == frames['again']['db'] == frames['list']['db'] == frames['answered']['db'], key)
    require(len(calls) == 1 + int(post) and frames['ready']['calls'] == 0 and
            frames['answered']['calls'] == len(calls), key)

    def greetings(order):
        return [('AGENT', i, GREETING[i], None) for i in order]

    require([t[:4] for t in joined(frames['ready']['db'])] == greetings(before), key)
    require(view['ready']['chips'] == (chips if entry in ('plain', 'late', 'between') else []), key)
    if change == 'rename':
        require(view['ready']['rows'][0]['name'] == '雪照', key)
    ask = ('USER', None, ASK, None)
    require([t[:4] for t in joined(calls[0]['seen'])] == greetings(before) + [ask], key)
    body = calls[0]['body']
    require(calls[0]['host'] == 'a.invalid' and body['model'] == 'a' and body['stream'], key)
    history = [dict(role='assistant', content=GREETING[i]) for i in before] + [dict(role='user', content=ASK)]
    sys = body['messages'][:-len(history)]
    require(body['messages'][-len(history):] == history and all(m['role'] == 'system' for m in sys) and
            bool(sys) == (mode == 'ROLEPLAY'), (key, body))
    prompt = '\n'.join(m['content'] for m in sys)
    require([i for i in PART if PART[i] in prompt] == list(lead) == [i for i in PART if '暗记' + i in prompt], key)
    if lead:
        actual = '青禾' if change == 'rename' else NAMES[lead]
        require(f'你是「{actual}」' in prompt and body.get('temperature') == dict(N=.2, S=.3, C=.4)[lead], key)
    else:
        require(body.get('temperature') not in (.2, .3, .4), key)
    require(len(final.get('prompt_builds', [])) == (mode == 'ROLEPLAY'), key)
    if post:
        target = calls[1]['body']
        context = target['messages'][-1]['content']
        require(calls[1]['host'] == 'b.invalid' and target['model'] == 'b' and not target.get('stream') and
                context.startswith('角色：' + NAMES.get(who, '角色') + '\n') and ASK in context and ANSWER in context and
                [i for i in PART if '暗记' + i in context] == list(lead), key)
        memory, = final['memories']
        require(''.join(m['content'] for m in history) == ''.join(line.split(': ',1)[1] for line in
                context.split('最近对话：\n', 1)[1].splitlines()[:-1] if line.startswith(('assistant: ', 'user: '))), key)
        require(memory['ownerId'] == (who or None) and memory['content'] == '客人问过下一班船。' and
                memory['conversationId'] == conv['id'] and memory['source'] == 'rule:auto_extract', key)
    else:
        require(not final.get('memories'), key)
    rows = joined(final, entry == 'late')
    require([t[:4] for t in rows] == greetings(greeting) + [ask, ('AGENT', None, full, 'a')] and
            rows[-1][-1] != done, key)
    if entry == 'late':
        require([t[:4] for t in joined(frames['answeredFirst']['db'])] == [ask, rows[-1][:4]], key)
        require(view['caught']['reason'] == 'UNIQUE constraint failed: branch_messages.branchId, branch_messages.position'
                and any(e[0] == 'update' and e[1] == 'branch_messages' and 'position + 1' in e[3] and
                        e[-1] == view['caught']['reason'] for e in row['trace']), key)
    if entry == 'between':
        require([t[:4] for t in joined(frames['inserted']['db'])] == greetings('N') + [ask] and
                frames['inserted']['calls'] == 1, key)
    if c['hold']:
        half = joined(frames['half']['db'])[-1]
        require(half == ('AGENT', None, '天亮', 'a', rows[-1][4], True), key)
        temp = view['half']['stream']
        require(temp['text'] == '天亮' and temp['partial'] and temp['id'] == '' and
                temp['name'] == ('雪照' if lead else '智能体') and view['half']['streamKey'] == lead and
                temp['image'] == ('fixture:light' if lead else ''), key)
    for stage in ('answered', 'again'):
        state = view[stage]
        require(state['cast'] == list(cast) and state['mode'] == mode and state['stream'] is None, key)
        for msg, (kind, id_, value, _, version, partial) in zip(state['rows'], rows, strict=True):
            label = '我' if kind == 'USER' else NAMES.get(id_, '智能体')
            if id_ == 'C':
                label = dict(rename='青禾', missing='智能体', sameKey='值班员').get(change, label)
            image = 'fixture:light' if id_ == 'C' and change != 'missing' else ''
            require(msg == dict(id=id_ or '', type=kind, name=label, image=image, fallback=label[0],
                                text=value, partial=partial, version=version), (key, stage, msg))
    return (mode, cast, before, lead, full, (who or 'unowned') if post else '-', greeting)


def verify(cases, rows):
    require(len({c['id'] for c in cases}) == 36, 'vectors')
    projections = {}
    counts = Counter()
    for c, row in zip(cases, rows, strict=True):
        result = check(c, row)
        projections[c['id']] = result
        counts.update(frames=len(row['frames']), calls=len(row['calls']), held=int(c['hold']))
        if result != 'cancel':
            counts.update([result[0]])
            counts.update(character=int(bool(result[3])), extracted=len(row['calls']) - 1)

    # Keep the corruptions local; each of these must be rejected before interpreting results.
    tests = [
        ('new-C-whole', lambda r: r['calls'][0].update(host='b.invalid')),
        ('new-C-whole', lambda r: r['calls'][0]['body'].update(temperature=.3)),
        ('new-N-whole', lambda r: r['calls'][0]['body']['messages'][-2].update(content='另一句')),
        ('new-C-auto-stop-held', lambda r: next(f for f in r['frames'] if f['stage'] == 'half')['view']['stream'].update(image='')),
        ('pick-C-auto-whole', lambda r: r['final']['memories'][0].update(ownerId=None)),
        ('new-NS-auto-whole', lambda r: r['frames'][-1]['view']['rows'][-1].update(id='N', name='阿芜')),
        ('new-S-whole', lambda r: r['frames'][-2]['view'].update(letter='阿')),
        ('late-N-auto-whole', lambda r: r['calls'][0]['body']['messages'].insert(0, dict(role='assistant', content='只见信封。'))),
    ]
    for key, mutate in tests:
        c, row = next((c, deepcopy(r)) for c, r in zip(cases, rows, strict=True) if c['id'] == key)
        mutate(row)
        try:
            check(c, row)
        except ValueError:
            continue
        raise AssertionError(key)
    print('case / mode / participants / opening at send / character in prompt / answer / memory / opening on return')
    for name, row in projections.items():
        print(name, *([v or '-' for v in row] if row != 'cancel' else [row]))
    print('observed', len(rows), dict(counts), 'rejected', len(tests), flush=True)


def sample(rows):
    """Feed the browser only synthetic readable strings. No diagnostic, request or inferred historical name."""
    scenes = []
    for i in 'NSC':
        row, = [r for r in rows if r['id'] == f'new-{i}-whole']
        view = {f['stage']: f['view'] for f in row['frames']}
        who = next(name for key, name in view['dialog']['choices'] if key == i)
        scenes.append(dict(key=i, name=who, title=view['list']['title'], cue=PART[i],
                           lines=[m['text'] for m in view['again']['rows']]))
    return scenes
