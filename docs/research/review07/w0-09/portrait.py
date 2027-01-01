"""W0-09: synthetic PNG sources, private files, character writes. Trusted HEAD only."""

import argparse
import base64
from copy import deepcopy
from io import BytesIO
import json
from pathlib import Path
import sys
import tempfile

from PIL import Image, UnidentifiedImageError

from check import HERE, capture_fixture
from edits import fields
from oracle import canonical, graph, require


def render(root):
    src = (root / 'app/src/main/java/ai/roleplay/ui/characters/CharactersScreens.kt').read_text()

    def between(start, end):
        require(src.count(start) == src.count(end) == 1 and src.index(start) < src.index(end), start)
        return src.split(start)[1].split(end)[0]

    main, _ = (HERE / 'probe.kt').read_text().split('// Restore scenario follows.\n')
    code = main.replace('import java.io.File', 'import ai.roleplay.ui.characters.DraftField\nimport java.io.File')
    code += (HERE / 'portrait.kt').read_text()
    blocks = dict(
        methods='    fun saveCharacter(' + between('    fun saveCharacter(', '    fun deleteCharacter('),
        rules=between('    var rules by remember {\n        mutableStateOf(\n', '\n        )\n    }\n    // 修复闪退：字段列表').rstrip(','),
        pick=between('rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->\n',
                     '\n    }\n    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss)'),
        remove='avatarPath =' + between('TextButton(onClick = { avatarPath =', ' }) { Text("移除") }'),
        save='vm.saveCharacter(' + between('            Button(\n                onClick = {\n                    vm.saveCharacter(',
                                            '\n                },\n                enabled = name.isNotBlank(),'))
    for anchor in ('fun saveAvatar(', 'input.copyTo(it)', 'vm.saveAvatar(editingId, saved)', 'onDismiss()'):
        require(''.join(blocks.values()).count(anchor) == 1, anchor)
    for key, value in dict(**blocks, root=str(root), python=sys.executable).items():
        anchor = '@@' + key + '@@'
        require(code.count(anchor) == 1, anchor)
        code = code.replace(anchor, json.dumps(value).replace('$', r'\$') if key in ('root', 'python') else value)
    return code


def pictures():
    photos = {}
    for i, key in enumerate('ABC'):
        stream = BytesIO()
        rgb = (50, 90 + 60 * i, 180)
        size = (3 + i, 4)
        Image.new('RGB', size, rgb).save(stream, format='PNG')
        photos[key] = stream.getvalue()
        with Image.open(BytesIO(photos[key])) as im:
            require(im.format == 'PNG' and im.size == size and im.getextrema() == tuple((v, v) for v in rgb), key)
    require(len({v[:24] for v in photos.values()}) == 3, 'unique prefixes')
    return photos


def vectors():
    cases = []

    def add(name, *steps, source='fixed', delete='', fault=False, off=False, clear=False):
        seed = fields()
        path = {'fixed': 'avatars/p.jpg', 'separate': 'original.png'}.get(source)
        if source == 'new':
            seed = without_target(seed)
        else:
            p = seed['characters'][0]
            require(p['id'] == 'p', name)
            p.update(greeting='原开场', avatarUri=f'ROOT/trial-{len(cases)}/files/{path}',
                     visibilityJson='{"keep":4}', promptOverride='在岸边', genParamsJson='{"keep":9}')
            if off:
                p['behaviorRulesJson'] = '[{"text":"迟到","enabled":false,"tag":"保留"}]'
        cases.append(dict(id=name, action=list(steps), initial=canonical(seed), create=source == 'new',
                          path=path, clear=clear, retry=False, late=delete == 'late',
                          competing=[['DELETE FROM characters WHERE id=?', ['p']]] if delete else [],
                          fault=['INSERT', 'characters'] if fault else None))

    add('back', 'cancel-picker')
    add('unreadable', 'unavailable')
    add('discard-picked', 'pick')
    add('pick-back', 'pick', 'cancel-picker')
    add('discard-removed', 'remove')
    add('read-error', 'cut')
    add('early-eof', 'short')
    add('stop-during-io', 'cancel-io')
    add('read-error-separate', 'cut', source='separate')
    add('stop-separate', 'cancel-io', source='separate')
    add('pick-sql-abort', 'pick', fault=True)
    add('remove-sql-abort', 'remove', fault=True)
    add('second-read-error', 'pick', 'cut-again')
    add('rename', 'save')
    add('rename-after-back', 'cancel-picker', 'save')
    add('rename-after-fault', 'cut', 'save')
    add('rename-with-pick', 'pick', 'save')
    add('rename-with-remove', 'remove', 'save')
    add('rename-disabled', 'save', off=True)
    add('clear-greeting', 'save', clear=True)
    add('new', 'save', source='new')
    add('new-with-pick', 'pick', 'save', source='new')
    add('deleted-then-save', 'save', delete='early')
    add('deleted-then-pick', 'pick', delete='early')
    add('save-then-deleted', 'save', delete='late')
    add('pick-then-deleted', 'pick', delete='late')
    return cases


def without_target(g):
    return canonical(dict(characters=[p for p in g['characters'] if p['id'] != 'p'],
                          character_fields=[f for f in g['character_fields'] if f['characterId'] != 'p']))


def capture(root, cases, photos):
    for i, c in enumerate(cases):
        folder = root / f'trial-{i}'
        (folder / 'files').mkdir(parents=True)
        for k in ('B', 'C'):
            (folder / f'{k}.png').write_bytes(photos[k])
        if c['path']:
            old = folder / 'files' / c['path']
            old.parent.mkdir(exist_ok=True)
            old.write_bytes(photos['A'])
    inputs = deepcopy(cases)
    for c in inputs:
        if c['path']:
            p = target(c['initial'])
            p['avatarUri'] = str(root / p['avatarUri'].removeprefix('ROOT/'))
    rows = capture_fixture(root, inputs, 'ai.roleplay.ui.data.PortraitGateTest', render)
    require(len(rows) == len(cases), 'missing cases')
    for i, row in enumerate(rows):
        folder = root / f'trial-{i}' / 'files'
        disk = {}
        for path in folder.rglob('*'):
            if path.is_file():
                require(path.resolve().is_relative_to(folder) and path.stat().st_size < 2048, 'unexpected photo')
                disk[str(path.relative_to(folder))] = base64.b64encode(path.read_bytes()).decode()
        require(disk == row['attempts'][-1]['refresh']['disk'], row['id'] + ' disk drift')
        row['disk'] = disk
    return json.loads(json.dumps(rows).replace(json.dumps(str(root) + '/')[1:-1], 'ROOT/'))


def decode(blob, photos):
    data = base64.b64decode(blob, validate=True)
    try:
        with Image.open(BytesIO(data)) as im:
            im.load()
    except (UnidentifiedImageError, OSError):
        return next((k + ':24' for k, v in photos.items() if data == v[:24]), 'invalid')
    return next((k for k, v in photos.items() if data == v), 'different')


def target(g):
    return next((p for p in g['characters'] if p['id'] == 'p'), None)


def wanted(c, saved):
    g = deepcopy(c['initial'])
    if c['competing']:
        return without_target(g), None
    if not saved:
        return g, 'A' if target(g) else None
    if c['create']:
        g['characters'].append(dict(graph('p')['characters'][0], createdAt=90))
    p = target(g)
    p.update(name='渡工', updatedAt=90)
    if c['clear']:
        p['greeting'] = None
    if 'pick' in c['action']:
        return canonical(g), 'B'  # compare actual content; no prescribed new filename
    if 'remove' in c['action']:
        p['avatarUri'] = None
    return canonical(g), 'A' if p['avatarUri'] else None


def issues(c, saved, observed, disk, prefix):
    expected, photo = wanted(c, saved)
    got = deepcopy(observed)
    errors = []
    p = target(got)
    if p:
        uri = p['avatarUri'] or ''
        actual = disk.get(uri.removeprefix(prefix), 'missing') if uri and uri.startswith(prefix) else (
            'unknown' if uri else None)
        if actual != photo:
            errors.append('photo')
        if target(expected):
            if photo == 'B':
                target(expected)['avatarUri'] = p['avatarUri']
            elif not uri:
                p['avatarUri'] = None  # null and empty are both no photo (not the same editor state)
    if c['path'] and disk.get(c['path']) != 'A':
        errors.append('old-file')
    if canonical(got)['characters'] != canonical(expected)['characters']:
        errors.append('person')
    if got['character_fields'] != expected['character_fields']:
        errors.append('fields')
    if set(got) != set(expected):
        errors.append('tables')
    return errors


def evidence(i, c, row, photos):
    name = c['id']
    base = without_target(c['initial']) if c['competing'] else c['initial']
    require(row['id'] == name and row['initial'] == c['initial'] and row['base'] == base, name + ': seed')
    projection = {k: [{a: v for a, v in item.items() if v is not None} for item in items]
                  for k, items in row['final'].items()}
    require(canonical(row['readback']) == canonical(projection), name + ': DAO')
    trace = row['trace']
    require(len(row['attempts']) == len(c['action']) and row['attempts'][-1]['after'] == row['final'], name)
    # At every boundary a second connection's last view must agree with the VM connection.
    state, count, step_count = base, 0, 0
    for event in trace:
        if event[0] in ('commit', 'rollback'):
            state = row['visible'][count]
            count += 1
        if event[0] == 'attempt':
            require(state == row['attempts'][step_count]['after'], name + ': visible')
            step_count += 1
    require(count == len(row['visible']) and step_count == len(c['action']), name + ': commits')
    if c['late']:
        arm, ready = trace.index(['arm']), trace.index(['ready'])
        require([e[0] for e in trace[arm+1:ready]] == ['select'] and trace[ready+1] == ['begin', 1]
                and trace[arm+1][-1] == ['p'], name + ': race')
    require([a['error'] for a in row['attempts'] if a['error']] == (['save fault'] if c['fault'] else []), name)
    if c['fault']:
        require(['rollback'] in trace and ['commit'] not in trace, name + ': missing rollback')
    prefix = f'ROOT/trial-{i}/files/'
    errors = set()
    for step, a in zip(c['action'], row['attempts'], strict=True):
        obs = a['refresh']
        require(obs['step'] == step and bool(obs.get('dismiss')) == (step == 'save'), name)
        if step in ('cut', 'cut-again', 'short', 'cancel-io', 'pick') and not c['create']:
            cut = step in ('cut', 'cut-again', 'short')
            source = 'C' if step == 'cut-again' else 'B'
            require(obs['open'] and obs['closedAt'] == (24 if cut else len(photos[source])), name + ': read')
            require(bool(obs.get('fault')) == (step in ('cut', 'cut-again')) and
                    bool(obs.get('short')) == (step == 'short') and bool(obs.get('eof')) == (not cut) and
                    bool(obs.get('cancelled')) == (step == 'cancel-io'), name + ': injection')
            require('mid' in obs and 'closedDisk' in obs, name + ': missing samples')
        if step == 'unavailable':
            require(obs['open'] and 'closedAt' not in obs, name)
        if step == 'cancel-picker':
            require('open' not in obs, name)
        for stage in ('mid', 'closedDisk', 'disk'):
            if stage in obs:
                obs[stage] = {k: decode(v, photos) for k, v in obs[stage].items()}
                if c['path'] and obs[stage].get(c['path']) != 'A':
                    errors.add('old-file')
        errors.update(issues(c, step == 'save', a['after'], obs['disk'], prefix))
    row['disk'] = {k: decode(v, photos) for k, v in row['disk'].items()}
    errors.update(issues(c, 'save' in c['action'], row['final'], row['disk'], prefix))
    return sorted(errors)


def self_test(photos):
    cases = {c['id']: c for c in vectors()}
    require(len(cases) == len(vectors()), 'duplicate ID')
    for key, blob in photos.items():
        for data, value in [(blob, key), (blob[:24], key + ':24')]:
            require(decode(base64.b64encode(data), photos) == value, key)
    c = cases['rename-with-pick']
    pre = c['initial']
    prefix = target(pre)['avatarUri'].removesuffix(c['path'])
    disk = {c['path']: 'A', 'candidate': 'B'}
    post = deepcopy(pre)
    target(post).update(name='渡工', updatedAt=90, avatarUri=prefix + 'candidate')
    require(not issues(c, False, pre, disk, prefix) and not issues(c, True, post, disk, prefix), 'good')
    require(issues(c, False, post, disk, prefix) and issues(c, True, pre, disk, prefix), 'timing')
    require(issues(c, True, post, dict(disk, candidate='B:24'), prefix) == ['photo'], 'bad image')
    require(issues(c, False, pre, {c['path']: 'B'}, prefix) == ['photo', 'old-file'], 'same path')
    post['character_fields'].pop()
    require(issues(c, True, post, disk, prefix) == ['fields'], 'field loss')
    print('oracle OK')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    for flag in ('self-test', 'observe', 'verify'):
        mode.add_argument('--' + flag, action='store_true')
    parser.add_argument('--events', action='store_true')
    args = parser.parse_args()
    photos = pictures()
    self_test(photos)
    if args.self_test:
        return 0
    cases = vectors()
    with tempfile.TemporaryDirectory(prefix='portrait-') as tmp:
        rows = capture(Path(tmp), cases, photos)
    passed = 0
    for i, (c, row) in enumerate(zip(cases, rows, strict=True)):
        errors = evidence(i, c, row, photos)
        if args.events:
            print(json.dumps(row, ensure_ascii=False, sort_keys=True))
        print(c['id'], ','.join(errors) or 'OK', row['disk'])
        passed += not errors
    print('total', len(rows), 'pass', passed, 'fail', len(rows) - passed)
    return 0 if args.observe or passed == len(cases) else 1


if __name__ == '__main__':
    try:
        raise SystemExit(main())
    except Exception as exc:
        print('INCOMPLETE:', repr(exc), file=sys.stderr)
        raise SystemExit(2)
