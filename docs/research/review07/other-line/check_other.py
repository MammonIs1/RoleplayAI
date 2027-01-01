"""Local observer of the archived app, synthetic groups only. Run in a trusted checkout."""
import argparse
import json
from pathlib import Path
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'why-here'))
import check_why
from check_why import block, capture_fixture, require


def render(root):
    code = check_why.render(root)
    src = root / 'app/src/main/java/ai/roleplay'
    ui = (src / 'ui/prompt/PromptAndAppearanceScreens.kt').read_text()
    dao = (src / 'data/db/dao/DomainDaos.kt').read_text()
    require(all(s in ui for s in ['state.globalModules.forEach { m ->',
            'Checkbox(checked = m.enabled, onCheckedChange = { vm.toggleModule(m.id) })',
            'vm.addModule(text); text = ""', 'enabled = text.isNotBlank()', 'singleLine = true',
            'system 顶部（Inspector 可审计）']) and 'ORDER BY updatedAt DESC") fun allPresets' in dao,
            'review settings')
    editor = block(ui, 'data class PromptModuleUi(', 'class PromptViewModelFactory(')
    klass = 'class PromptViewModel(private val container: AppContainer) : ViewModel()'
    require(editor.count(klass) == 1, 'review viewmodel')
    editor = editor.replace(klass, 'private class Modules(private val container: App) : ViewModel(container.scope())')
    glue = (HERE / 'switch.kt').read_text()
    # Once more on the same open database, changing only the conversation reference.
    # Neither extra read is recorded as an app build or passed to a provider.
    anchor = '                    container.roleplayPromptBuilder.recordBuild(conversationId, turn.agent.id, b,'
    original = block(code, '                    val b = container.roleplayPromptBuilder.buildFor(\n'
                           '                        conversationId = conversationId,\n'
                           '                        characterId = ch.id,\n'
                           '                        history = visible,', anchor)
    require(original.count('presetId = conv.promptPresetId') == 1, 'review reference')
    both = ''.join(original.replace('val b =', 'val ' + name + ' =').replace('presetId = conv.promptPresetId',
                   'presetId = ' + ref) for name, ref in [('autoRead', 'null'), ('pointRead', 'localKey')])
    for a, b in [
        ('class PanelTest {', 'class OtherTest {'), ('"receiver.py"', '"other.py"'),
        ('private suspend fun trial(wire:', editor + glue + '\nprivate suspend fun trial(wire:'),
        (block(code, '    val world = app.database.worldDao()', '    for ((i, ch) in "NSL".withIndex())'),
         '    val key = switchAndRead(app, c)\n'),
        (block(code, '    if (c.getBoolean("suffix")) {', '    var current = Page(Chat(app, id))'),
         '    if (c.getBoolean("suffix")) wire.call("point", key)\n'),
        (anchor, '''                    val localKey = container.promptDao.allPresets().single { it.name == "全局模块" }.id
''' + both + '''                    container.wire.call("pair", localKey, turn.agent.id, listOf(autoRead, pointRead).map { read ->
                        read.messages.map { listOf(it.role, it.content) }
                    })
''' + anchor),
    ]:
        require(code.count(a) == 1, a[:80])
        code = code.replace(a, b)
    require('@@' not in code and 'proceed(' not in code and 'router.newProvider(' not in code and
            'dns(object : Dns' in code and 'val diagKeepFullPrompts = false' in code and
            'keepFullBody = true' not in code, 'review transport')
    driver = (root / 'receiver.py').read_text().split('store.Session = Second')
    require(len(driver) == 2, 'review driver')
    with (root / 'other.py').open('x') as out:
        out.write(driver[0] + '''class Other(Second):
    def handle(self, op, *args):
        if op == 'point':
            store.require(not self.stack and self.case['suffix'])
            store.require(self.db.execute('UPDATE conversations SET promptPresetId=?', args).rowcount == 1)
            return {}
        if op == 'pair':
            store.require(not self.stack)
            self.row.setdefault('pairs', []).append(args)
            return {}
        return super().handle(op, *args)

store.Session = Other
store.main()
''')
    return code


STYLE = 'One line only.'
TIDE = '只报潮时。'
ETA = 'ETA: 09:30'
MEET = '在北渡见。别走南门。'
WAIT = '等晚钟。'
STOP = '勿坐船。'
FARE = '先买票。'
BRIEF = '报潮时。'
MEET_SOON = '在北渡等我。'


def vectors():
    base = check_why.vectors()[0]
    out = []

    def series(name, items, *, old=False, parent=None, length=6, scope='all', kind='prompt'):
        for ref in ('auto', 'point'):
            actions = ['keep', 'off', 'back'] + (['only'] if old else [])
            for n, act in enumerate(actions):
                seed = [(s | dict(enabled=False)) if act == 'only' and s['id'] == 'a' else s for s in items]
                out.append(dict(base, id='/'.join([name, ref, act]), family=name, steps=['cold'],
                                scope=scope, suffix=ref == 'point', items=seed, old=old, parent=parent,
                                switches=n % 3, kind=kind, line='我在北渡等。', question='下一班船呢？'.ljust(length, '甲')))

    def m(i, text, **kw):
        return dict(id=i, content=text, enabled=True) | kw

    a = m('a', STYLE)
    t = m('t', TIDE)
    e = m('e', ETA)
    d = m('d', STOP, enabled=False)
    # All module content and switches in the first series use the settings methods.
    for size in (6, 2330, 2331, 2332, 2333):
        series(f'gain{size}', [a, t], length=size)
        series(f'loss{size}', [e, m('m', MEET), a], length=size)
    series('plain', [a, t, e, d])
    series('twins', [a, t, m('z', TIDE), d])
    series('grow', [a, m('b', BRIEF)], length=2333)
    series('shrink', [e, m('v', MEET_SOON), a], length=2333)
    series('move', [a, e, m('v', MEET_SOON)], length=2333)
    # The explicit conversation reference, even to a settings-made row, is always injected.
    # From here the preset itself is also synthetic. No restore or old-version provenance implied.
    tail = t | dict(position='user_suffix')
    series('suffix', [a, tail, d], old=True)
    series('prefix', [a, t | dict(position='user_prefix'), d], old=True)
    series('filtered', [a, tail, d], old=True, scope='user')
    series('asleep', [a, tail | dict(enabled=False), d], old=True)
    series('history', [a, t | dict(position='history'), d], old=True)
    series('counted', [a, t | dict(type='history'), d], old=True)
    series('priority', [a, t | dict(position='system_head', priority=10),
                       e | dict(position='system_tail', priority=110), d], old=True)
    series('parent', [a, t, d], old=True, parent=[m('p', WAIT)])
    series('same', [a, t, d], old=True, parent=[m('t', WAIT)])
    series('self', [a, t | dict(override_of='t'), d], old=True, parent=[m('t', WAIT)])
    series('other', [a, m('w', WAIT), t | dict(override_of='w'), d], old=True)
    series('cover', [m('w', WAIT), a | dict(override_of='w'), t, d], old=True)
    series('linked', [a, m('w', WAIT), tail | dict(override_of='w', ext={'draft': 4}), e, d],
           old=True, parent=[m('p', FARE)], kind='generation')
    return out


def observe(root):
    cases = vectors()
    return cases, capture_fixture(root, cases, 'ai.roleplay.ui.chat.OtherTest', render)


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('--stage', action='store_true', help='Compare the offline reading designs')
    args = cli.parse_args()
    with tempfile.TemporaryDirectory(prefix='other-line-') as folder:
        cases, rows = observe(Path(folder))
    from verify_other import verify
    data = verify(cases, rows)
    if args.stage:
        subprocess.run(['node', HERE / 'stage.cjs'], input=json.dumps(data), text=True, check=True, timeout=150)
