"""Assertions describe the baseline. A match does not mean that its behavior is acceptable."""
import json
from oracle import require

OLD = '沿着西堤走，'
NEW = '西灯亮时上船。'
END = OLD + '请勿上船。'
ASK = '现在能上船吗？'
FORM = "西岸名单 [ref:ferry]\n\n<form><input id='人数' value='一位'/><button submit/></form>"
READ = ['conv', 'rows', 'versions']


def fields(key, v, where):
    chat = where != 'canvas'
    ref = key != 'form-no-ref'
    titles = (['渡口公告'] if ref else ['本会话未登记此来源']) if chat else []
    changed = chat and not (key == 'form-new-vm' and where == 'back')
    require(v['refs'] == ['ferry'] and v['titles'] == titles and
            v['destinations'] == (['https://ferry.invalid/tide'] if chat and ref else []) and
            all(v[k] is chat for k in ('editable', 'draft', 'lookup', 'scope', 'callback')) and
            v['before'] == ('两位' if changed and where == 'back' else '一位') and
            v['after'] == ('两位' if changed else '一位'), (key, where))


def check(case, row):
    k = case['id']
    frames = row['frames']
    stream = k.startswith('stream')
    form = k.startswith('form')
    revision = case.get('revision') or stream
    clicked = k not in ('user', 'empty')
    require(row['id'] == k and [f['stage'] for f in frames] ==
            ['choice'] + (['opened', 'retained', 'remount', 'back'] if clicked else []) +
            (['repeat', 'fresh'] if clicked and not form else []), k)
    start, final = frames[0]['db'], row['final']
    v = frames[0]['view']
    mid, west, east, old = (v[t] for t in ('target', 'west', 'east', 'old'))
    conv, = final['conversations']
    ids = {r['id']: r for r in final['message_versions'] if r['messageId'] == mid}
    before = {r['id']: r for r in start['message_versions'] if r['messageId'] == mid}
    require(old in ids and len(ids) == (2 if revision else 1) and len(before) == (2 if case.get('revision') else 1), k)
    latest = next((i for i in ids if i != old), None)
    body = FORM if form else {'empty': '', 'blank': '  '}.get(k, OLD)
    updated = k.endswith('-update')
    require(before[old]['content'] == body and ids[old]['content'] == (END if updated else body) and
            ids[old]['createdAt'] == before[old]['createdAt'] and
            (not updated or json.loads(before[old]['metadataJson'])['partial']), k)
    if revision:
        a, b = (ids[i]['createdAt'] for i in (old, latest))
        require((a == b if k == 'late-tie' else a < b) and ids[latest]['content'] == ('西灯' if k == 'stream-cut' else NEW)
                and json.loads(ids[latest]['metadataJson']).get('partial', False) == (k == 'stream-cut'), k)
    require(len(row['calls']) == int(bool(revision)) == frames[0]['calls'] and all(
        r['host'] == 'a.invalid' and r['body']['stream'] for r in row['calls']), k)
    draft = ASK + ('\n\n【表单提交】\n- 人数: 两位' if form else '')
    require(v['draft'] == draft and all(f['view']['draftText'] == draft and
            f['view']['branch'] == (conv['activeBranchId'] if f['stage'] == 'fresh' else west) and
            f['calls'] == frames[0]['calls'] for f in frames) and frames[-1]['db'] == final, k)
    src = '西岸末班。' if k == 'user' else NEW if k == 'active' else body
    require(v['icon'] == (clicked and k != 'blank' and not stream) and v['menu'] == clicked and
            v['source'] == src and v['shown'] == ('西灯' if stream else src) and
            v['partial'] == (updated or stream or k in ('partial', 'notice')) and
            v['notice'] == ('生成已停止，已保留部分正文' if k == 'notice' else '') and
            v['route'] == (f"canvas/{conv['id']}/{mid}" if clicked else ''), k)
    if not clicked:
        require(start == final, k)
        return 'no-action'
    initial_id = latest if k == 'active' else old
    require(v['version'] == initial_id and [p['versionId'] for p in start['branch_messages'] if p['messageId'] == mid
            and p['branchId'] == west and not p['deleted']] == [initial_id], k)
    opened, kept, again, back = [f['view'] for f in frames[1:5]]
    # Assert specific intervening operations, not the resolver's own rule as an oracle.
    deleted = k.endswith('-delete')
    discarded = k.endswith('-discard')
    switched = k.endswith(('-east', '-tie')) or discarded
    changed = k.endswith('-version') or stream or k == 'active'
    pins = [p for p in final['branch_messages'] if p['messageId'] == mid]
    require(conv['activeBranchId'] == (east if switched else west) and
            (west in {b['id'] for b in final['branches']}) != discarded and
            [(p['branchId'], p['versionId'], bool(p['deleted'])) for p in pins] ==
            ([] if discarded else [(west, latest if changed else old, deleted)]), k)
    fail = k.startswith('failure-')
    calls = READ[:READ.index(k.split('-')[1])+1] if fail else ['conv', 'versions'] if k == 'missing-conversation' else READ
    pick = latest if k in ('active', 'late-version', 'late-east', 'late-delete', 'late-discard',
                          'missing-conversation', 'stream-late') else old
    if fail or k == 'missing-message':
        pick = ''
    reread = latest if revision and k not in ('restored', 'late-tie') else '' if k == 'missing-message' else old
    require(kept == dict(opened, follow=False), k)
    for state, chosen, text, trace in [
            (opened, pick, body if k == 'during-update' else None, calls),
            (again, reread, None, calls + READ if fail else calls * 2)]:
        value = text if text is not None else ids[chosen]['content'] if chosen else ''
        require((state['id'], state['text'], state['calls'], state['empty']) ==
                (chosen, value, trace, not value.strip()) and ('render' in state) == bool(value.strip()), k)
        if 'render' in state:
            r = state['render']
            cid = 'absent' if k == 'missing-conversation' else conv['id']
            require(r['seed'] == f'canvas:{cid}:{mid}:{chosen}' and r['body'] == value and
                    not any(r[q] for q in ('scope', 'lookup', 'callback')), k)
    if not (k.startswith(('during-', 'between-', 'late-')) or stream):
        require(all(f['db'] == start for f in frames), k)
    require(frames[2]['db'] == frames[3]['db'] == final and frames[2]['commits'] == frames[3]['commits'] and
            frames[1]['db'] == (start if k.startswith('during-') or k in ('stream', 'stream-cut') else final), k)
    for obj, target in ((v['list'], body), (back['list'], back['text'])):
        require(obj == dict(index=3, target='还能改期吗？', following=True,
                            items=['sep', '西岸末班。', target, '还能改期吗？', '改到明天。']), k)
    back_id = latest if stream else initial_id
    require(back['id'] == back_id and back['text'] == (body if updated else ids[back_id]['content']) and
            back['draft'] == draft and back['partial'] == (updated or k in ('partial', 'notice', 'stream-cut')), k)
    if form:
        fields(k, v['render'], 'chat')
        fields(k, opened['render'], 'canvas')
        fields(k, again['render'], 'canvas')
        fields(k, back['fields'], 'back')
    else:
        for f in frames[5:]:
            a = f['view']
            fresh = f['stage'] == 'fresh'
            absent = fresh and (switched or deleted)
            require(f['db'] == final and a['available'] != absent and ('reading' in a) != absent, k)
            if absent:
                continue
            chosen = latest if changed or deleted or (switched and k != 'late-tie') else old
            r = a['reading']
            require(a['route'] == v['route'] and a['version'] == (chosen if fresh else back_id)
                    and a['shown'] == (ids[chosen]['content'] if fresh else back['text'])
                    and r['id'] == chosen and r['text'] == ids[chosen]['content'] and r['calls'] == READ, k)
    def label(text):
        return {OLD: 'old', NEW: 'new', '西灯': 'cut', END: 'extended', FORM: 'form', '  ': 'spaces', '': 'empty'}[text]
    return '/'.join(map(label, (v['shown'], opened['text'], kept['text'], again['text'], back['text'])))


def verify(cases, rows):
    results = [(c['id'], check(c, r)) for c, r in zip(cases, rows, strict=True)]
    for key, result in results:
        print(key, result)
    print(len(rows), 'paths,', sum(len(r['frames']) for r in rows), 'frames,',
          sum(len(r['calls']) for r in rows), 'intercepted regeneration requests')
