"""Ordinary CHAT, synthetic inputs, private HEAD archive. No application or device edits."""
from pathlib import Path
import sys
import tempfile

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'draft-receipt'))
import check_drafts
from check import capture_fixture
from oracle import require


def render(root):
    code = check_drafts.render(root)
    ui = root / 'app/src/main/java/ai/roleplay/ui'
    chat = (ui / 'chat/ChatScreen.kt').read_text()
    buttons = (ui / 'components/CopyButton.kt').read_text()
    require(all(s in buttons for s in ('if (onRetry != null)', 'TextButton(onClick = onRetry)',
                                       'if (onDismiss != null)', 'IconButton(onClick = onDismiss)')) and
            'val error by vm.error.collectAsStateWithLifecycle()' in chat and
            'branches.forEach { b -> Row(Modifier.fillMaxWidth().clickable { vm.switchBranch(b.id)' in chat,
            'review error affordance')

    def sub(src, old, new):
        require(src.count(old) == 1, old)
        return src.replace(old, new)

    def line(tag):
        s, = [s for s in chat.splitlines() if tag in s]
        return s.strip()

    # Capture the application row's *nullable* actions. Drop only its layout modifier.
    head = line('error?.let { msg -> ai.roleplay.ui.components.CopyableErrorRow(')
    row = chat[chat.index(head):].split('            ) }', 1)[0] + '            ) }'
    row = sub(row, 'ai.roleplay.ui.components.CopyableErrorRow(', 'Bar(')
    row = sub(row, 'Modifier.padding(horizontal = RSpacing.screenH), ', '')
    helpers, actions = (HERE / 'bar.kt').read_text().split('// Actions\n')
    driver, end = (root / 'driver.py').read_text().split('store.Session = First\n')
    require(end.strip() == 'store.main()', 'driver')
    with (root / 'meter.py').open('x') as f:
        f.write(driver + (HERE / 'meter.py').read_text())
    for old, new in [
        ('"driver.py"', '"meter.py"'),
        ('class DraftReceiptTest {', 'class SavedAnswerTest {'),
        ('private class Sink :', helpers + '\nprivate class Sink :'),
        ('@@bar@@', row),
        ('@@model@@', line('val currentOption = modelOptions.firstOrNull') + '\n    ' + line('val currentModelLabel = ')),
        ('@@label@@', line('else -> "$currentModelLabel · 思考 ').split('else -> ')[1]),
        ('        .put("error", vm.error.value ?: "")', '        .put("detail", detail(vm))'),
        ('r.baseUrl == "https://${r.model}.invalid"',
         'r.model in setOf("a", "b") && r.baseUrl in setOf("https://${r.model}.invalid", "https://moved.invalid")'),
        ('val firstSheet = "西岸潮表·甲"', 'val firstSheet = "西岸潮表·甲：蓝旗37"'),
        ('    x.sheet.type(question)\n    x.vm.stageSearch(firstSheet)', '''    if (c.getBoolean("backup")) {
        edit(app, checkNotNull(x.vm.currentModelId.value), "初校", x.vm.modelOptions.value.single { it.providerName == "乙站" }.id)
    }
    x.sheet.type(question)
    x.vm.stageSearch(firstSheet)'''),
        ('                "west" -> switch(x, west)', actions + '                "west" -> switch(x, west)'),
        ('var canRetryGeneration = true', 'var canRetryGeneration by mutableStateOf(true)'),
    ]:
        code = sub(code, old, new)
    require('@@' not in code and 'proceed(' not in code and code.count('vm::retryLastGeneration') == 1 and
            code.count('retryLastGeneration()') == 1 and 'fun retryLastGeneration()' in code and
            'dns(object : Dns' in code and 'if (vm.canRetryGeneration)' in row, 'review forwarding')
    return code


def vectors():
    cases = []

    def add(name, steps='', fault=(1,), **kw):
        cases.append(dict(id=name, steps=('send ' + steps).split(), initial={}, fault=fault,
                          backup=kw.pop('backup', False), **kw))

    add('leave')
    add('close', 'dismiss')
    add('reopen', 'reopen')
    add('cold', 'fresh')
    add('remount', 'remount again')
    add('same', 'again')
    add('other-line', 'east again west')
    add('empty-line', 'main again west')
    add('roundtrip', 'east west again')
    add('model', 'model again')
    add('both', 'east model again')
    add('pending', 'revise stage again')
    add('two-actions', 'revise stage model again send')
    add('same-sheet', 'revise restage again send')
    add('new', 'revise stage send')
    add('close-new', 'dismiss revise stage send')
    add('retype', 'first send')
    add('reopen-new', 'revise stage reopen send')
    add('new-line', 'east model revise stage send')
    add('other-owner', 'open y-east y-model again')
    add('stale', 'open y-edit y-stage y-send again')
    add('stale-line', 'open y-east y-model y-edit y-stage y-send again')
    add('moved', 'move again')
    add('moved-reopen', 'move reopen revise send')
    add('disabled', 'disable again')
    add('fallback', 'disable again', backup=True)
    add('fallback-new', 'disable revise stage send', backup=True)
    add('fallback-again', 'disable revise stage send again', backup=True)
    add('fallback-pending', 'disable revise stage again', backup=True)
    add('double-fault', 'again again', (1, 2))
    add('prior', 'east model revise send fresh', (2,))
    add('control', 'fresh', ())
    add('unknown', 'again', (), lost=True)
    add('unknown-close', 'dismiss fresh', (), lost=True)
    add('no-answer', 'again', empty=True)
    add('no-answer-ok', 'again', (), empty=True)
    add('same-text', 'again', echo=True)
    add('usage-alt', alt=True)
    add('usage-part', part=True)
    add('usage-part-ok', 'fresh', (), part=True)
    add('usage-output-ok', 'fresh', (), output=True)
    add('usage-none', none=True)
    add('write-fault', fault=())
    return cases


def observe(root):
    cases = vectors()
    return cases, capture_fixture(root, cases, 'ai.roleplay.ui.chat.SavedAnswerTest', render)


if __name__ == '__main__':
    with tempfile.TemporaryDirectory(prefix='saved-answer-') as tmp:
        cases, rows = observe(Path(tmp))
    from inspect_saved import verify
    verify(cases, rows)
