"""Local round trips in a trusted checkout. Do not use a device, private data or a live site."""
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
    ui = (src / 'ui/world/WorldScreens.kt').read_text()
    dao = (src / 'data/db/dao/DomainDaos.kt').read_text()
    require(dao.count('ORDER BY priority DESC, sortOrder') >= 2 and
            '@Insert(onConflict = OnConflictStrategy.REPLACE) fun upsertEntry' in dao and
            all(k in ui for k in ['entryEditor = e', 'vm.toggleEntry(d.world.id, e)',
                'newEntry = true', 'viewModelScope.launch {', 'openWorld(worldId)']), 'review entry path')
    form = block(ui, 'private fun EntryEditorDialog(', 'private fun StateEditorDialog(')
    require(all(k in form for k in ['enabled = content.isNotBlank()', 'onDismissRequest = onDismiss',
                'TextButton(onClick = onDismiss)', 'onValueChange = { title = it }', 'onValueChange = { keywords = it }',
                'it.filter { ch -> ch.isDigit() }']), 'review fields')
    methods = (block(ui, '    data class UiState(', '    init { refresh() }') +
               block(ui, '    fun openWorld(', '    fun closeDetail(') +
               block(ui, '    fun saveEntry(', '    fun saveState('))
    # Keep state initializers, the submit expression and both callbacks. No composable is run.
    glue = (HERE / 'edit.kt').read_text()
    for key, part in [
        ('methods', methods),
        ('init', block(form, 'private fun EntryEditorDialog(', '    AlertDialog(').replace('private fun', 'fun')
         .replace(' by remember {', ' = run {').replace('mutableStateOf(', 'initial(')),
        ('submit', block(form, '                    onSave(', '\n                },\n                enabled =')),
        ('callback', block(ui, '    if (newEntry || entryEditor != null)', '    if (newState || stateEditor != null)')),
    ]:
        require(glue.count('@@' + key + '@@') == 1, key)
        glue = glue.replace('@@' + key + '@@', part)
    for a, b in [
        ('class PanelTest {', 'class TitleTest {'), ('"receiver.py"', '"title.py"'),
        ('private val root = ', 'import ai.roleplay.ui.world.WorldDetail\n\nprivate val root = '),
        ('    val promptDao = database.promptDao()', '    val worldDao = database.worldDao()\n    val promptDao = database.promptDao()'),
        ('private suspend fun trial(wire:', glue + '\nprivate suspend fun trial(wire:'),
        (block(code, '    val world = app.database.worldDao()', '    for ((i, ch) in "NSL".withIndex())'),
         '    roundTrip(app, c)\n'),
    ]:
        require(code.count(a) == 1, a[:80])
        code = code.replace(a, b)
    require('@@' not in code and 'proceed(' not in code and 'router.newProvider(' not in code and
            'dns(object : Dns' in code and 'val diagKeepFullPrompts = false' in code, 'review transport')
    driver = (root / 'receiver.py').read_text().split('store.Session = Second')
    require(len(driver) == 2, 'review receiver')
    with (root / 'title.py').open('x') as out:
        out.write(driver[0] + '''class Book(Second):
    def handle(self, op, *args):
        if op == 'frame' and args[0].startswith('book:'):
            args[1]['keys'] = dict(self.db.execute('SELECT id, rowid FROM worldbook_entries'))
        return super().handle(op, *args)

store.Session = Book
store.main()
''')
    return code


NEW = '撤回八点。改九点。'
OLD = '八点开船。'
LONG = '南市今晨最后核准公布的渡口开船时刻勘误'
KEY = '紫帆'


def vectors():
    rows = []
    base = check_why.vectors()[0]

    def series(name, entries, *, line='我见紫帆了。', pad=0, scope='all', title='勘误',
               actions=('cancel', 'same', 'rename')):
        for action in actions:
            rows.append(dict(base, id=name + '/' + action, family=name, editAction=action, changeTitle=title,
                             steps=['cold'], line=line, entries=entries, scope=scope, question='下一班船呢？' + '甲'*pad))

    def entry(title='改时', body=NEW, words=KEY, rank=0, **kw):
        return dict(title=title, body=body, words=words, rank=rank, **kw)

    # No injected old fields. Default priority and sortOrder tie; creation order is deliberate.
    for n in (399, 400, 401):
        series(f'tie{n}', [entry(body=NEW.ljust(n, '潮')), entry('旧表', OLD.ljust(400, '浪'))])
    series('higher', [entry(body=NEW.ljust(401, '潮'), rank=1), entry('旧表', OLD.ljust(400, '浪'))])
    series('cap', [entry(body=NEW.ljust(401, '潮'), budget='1'), entry('旧表', OLD.ljust(400, '浪'))])
    series('switch', [entry(body=NEW.ljust(401, '潮')), entry('旧表', OLD.ljust(400, '浪'))],
           actions=('off', 'on'))
    for pad in [0, 2307, 2308, 2309]:
        series('length' + str(pad), [entry(rank=10), entry('旧表', rank=20, body=OLD)], pad=pad, title=LONG)
    for word in ['紫帆', '白帆', '红帆', '金帆']:
        series('split' + word, [entry(words=' 紫帆，白帆, ,红帆， ')], line='我见' + word + '了。')
    series('title-word', [entry(words='白帆')], title=KEY)
    series('recurse', [entry(body='改查晚钟。', recursive=True), entry('勘误', NEW, words='晚钟', rank=2)])
    series('regex', [entry(words='', regex='紫[舟帆]')])
    series('disabled', [entry(off=True)])
    # Synthetic older rows only. Not a live restore, and not expressible as such in the editor.
    for mark in [',', '，']:
        for text in ['紫帆', '紫帆' + mark + '白帆']:
            series('literal' + mark + str(len(text)), [entry(legacy=dict(keys=['紫帆' + mark + '白帆']))], line=text)
    gate = [dict(type='keyword', value='放行')]
    correction = entry('更正', NEW, '银灯', rank=5, legacy=dict())
    gate_only = [entry(legacy=dict(conditions=gate))]
    series('gate', gate_only)
    series('gate-ok', gate_only, line='紫帆放行。')
    series('gate-hidden', gate_only, scope='user')
    series('ref', [entry('旧表', OLD, legacy=dict(refs=['e1'])), correction], title='航表')
    series('ref-direct', [entry('旧表', OLD, legacy=dict(refs=['e1'])), correction], title='航表', line='紫帆银灯。')
    series('ref-stop', [entry('旧表', OLD, legacy=dict(refs=['e1'])), dict(correction, off=True)], title='航表')
    series('sort', [entry(body=NEW.ljust(401, '潮'), legacy=dict(order=2)),
                    entry('旧表', OLD.ljust(400, '浪'), legacy=dict(order=1))])
    combo = [entry('旧表', OLD, legacy=dict(order=7, refs=['e1'], conditions=gate, keys=['紫帆，白帆'])), correction]
    series('mixed', combo, title='航表')
    series('mixed-ok', combo, title='航表', line='紫帆，白帆放行。')
    return rows


def observe(root):
    cases = vectors()
    return cases, capture_fixture(root, cases, 'ai.roleplay.ui.chat.TitleTest', render)


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('--stage', action='store_true', help='Compare three local reading designs')
    args = cli.parse_args()
    with tempfile.TemporaryDirectory(prefix='book-title-') as folder:
        cases, rows = observe(Path(folder))
    from verify_title import verify
    data = verify(cases, rows)
    if args.stage:
        subprocess.run(['node', HERE / 'stage.cjs'], input=json.dumps(data), text=True, check=True, timeout=120)
