"""Trusted repository only. A disposable offline JVM; never install or connect to providers."""
from pathlib import Path
import sys
import tempfile

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'first-question'))
import check_first
from check import capture_fixture
from oracle import require


def render(root):
    # Reuse the network-denying container, generated adapters, VM extracts and SQLite observer.
    code = check_first.render(root)
    chat = (root / 'app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt').read_text()

    def unique(s, key):
        require(s.count(key) == 1, key)
        return s.index(key)

    def block(s, start, end):
        i, j = unique(s, start), unique(s, end)
        require(i < j, start)
        return s[i:j]

    def line(tag):
        found, = [s for s in chat.splitlines() if tag in s]
        return found.strip()

    require('showMore = false; showBranches = true' in chat and
            'clickable { vm.switchBranch(b.id); showBranches = false }' in chat and
            'onSetModel = { vm.setModelConfig(it) }' in chat and
            'vm.stageSearch(text)' in chat and 'onClick = { vm.clearSearch(ctx) }, enabled = !isGenerating' in chat and
            'var input by rememberSaveable(conversationId)' in chat, 'review interaction paths')
    # No live Android trace facility on the host. Don't turn on general "return default values".
    trace = root / 'app/src/test/java/android/os/Trace.java'
    trace.parent.mkdir(parents=True, exist_ok=True)
    with trace.open('x') as out:
        out.write('''package android.os;
public final class Trace {
    public static void beginSection(String ignored) {}
    public static void endSection() {}
}
''')
    imports, experiment = (HERE / 'screen.kt').read_text().split('// Experiment\n')
    callback = block(chat, '    var input by rememberSaveable(conversationId)', '    var showModelPicker by remember')
    for old, new in [('        vm.sendUserMessage(text) {', '        vm.sendUserMessage(text) {\n            onReceipt("receipt-in")'),
                     ('                vm.saveDraft("")\n            }', '                vm.saveDraft("")\n            }\n            onReceipt("receipt-out")')]:
        unique(callback, old)
        callback = callback.replace(old, new)
    # Pause only after the outer COMMIT/ROLLBACK, before KTX receives endTransaction's return.
    for old, new in [
        ('private val root = ', imports + '\nprivate val root = '),
        ('    val contextBuilder = ', '    val branches = ai.roleplay.domain.usecase.BranchUseCase(messageStore)\n    val contextBuilder = '),
        ('    override fun beginTransaction() { wire.call("begin") }', '''    var afterEnd: (() -> Unit)? = null
    private var depth = 0
    override fun beginTransaction() { wire.call("begin"); depth++ }'''),
        ('    override fun endTransaction() { wire.call("end") }', '''    override fun endTransaction() {
        wire.call("end")
        if (--depth == 0) afterEnd?.let { afterEnd = null; it() }
    }'''),
        (block(code, 'private class Draft(', 'private suspend fun ViewModel.settle()'), ''),
        ('        val first = add("a")', '        if (action == "pair") add("b")\n        val first = add("a")'),
        ('private class Chat(private val container: App, val conversationId: String) : ViewModel(container.scope()) {',
         'private class Chat(private val container: App, val conversationId: String) : ViewModel(container.scope()) {\n    ' + line('fun switchBranch(')),
        (block(code, 'private suspend fun trial(', '@OptIn(ExperimentalCoroutinesApi::class)\nclass FirstTest'), experiment),
        ('class FirstTest {', 'class DraftReceiptTest {'),
        ('@@compose@@', callback), ('@@blocked@@', line('val searchBlocked = ')),
        ('@@edit@@', line('OutlinedTextField(value = input, onValueChange').split('onValueChange = ')[1].split(', modifier')[0]),
        ('@@enabled@@', line('else { FilledIconButton(onClick = { sendInput() }').split('enabled = ')[1].split(', modifier')[0]),
    ]:
        unique(code, old)
        code = code.replace(old, new)
    send = block(code, '    fun sendUserMessage(', '    private fun maybeAutoTitle(')
    require('@@' not in code and 'proceed(' not in code and 'draftCache[' not in experiment and
            send.count('container.database.withTransaction {') == 1 and
            code.count('vm.sendUserMessage(text)') == 1, 'review trial')
    return code


def vectors():
    cases = []

    def add(name, steps):
        cases.append(dict(id=name, initial={}, steps=steps.split()))

    add('roundtrip', 'east revise west')
    add('reword', 'east revise west send')
    add('direct', 'send')
    add('before', 'east send')
    add('cleared', 'east clear send')
    add('queued', 'accept east commit release')
    add('queued-return', 'accept east west commit release')
    add('after', 'accept commit east release')
    add('after-return', 'accept east commit west release')
    add('queued-model', 'accept model commit release')
    add('after-model', 'accept commit model release')
    add('model-return', 'accept model commit model-a release')
    add('both', 'accept east model commit west release')
    add('other-branch', 'open accept y-east commit release')
    add('other-model', 'open accept y-model commit release')
    add('stop', 'accept stop east commit release')
    add('stop-after', 'accept commit stop east release')
    add('write-fault', 'accept east commit release retry-write')
    add('swap', 'accept revise stage east commit release send')
    add('same-material', 'accept commit revise restage release send')
    add('same-edit', 'accept commit revise first restage release')
    add('form', 'accept commit form release')
    add('two-before', 'open accept y-edit commit release')
    add('two-after', 'open accept commit y-edit release')
    add('two-reopen', 'open accept commit y-edit release y-reopen')
    add('two-save', 'open accept commit y-edit y-stage release y-restore y-send')
    add('two-send', 'open accept commit y-edit y-stage release y-send')
    add('other-owner', 'open accept y-edit revise commit release')
    add('raw-reference', 'accept commit stash release recover')
    add('raw-retyped', 'accept commit stash recover revise release send')
    add('no-map', 'accept commit remount release send')
    add('cache-v-map', 'open stash y-edit y-east recover send')
    add('cache-only', 'open y-edit y-east remount send')
    add('holder-after', 'accept commit park release resume')
    add('holder-before', 'accept commit park resume release')
    add('holder-key', 'accept commit park rekey release send')
    add('holder-same', 'open park y-edit y-east resume send')
    add('holder-new', 'open park y-edit y-east rekey send')
    add('vm-new', 'east reopen send')
    add('vm-new-map', 'east reopen-map send')
    add('app-new', 'east fresh')
    add('app-new-map', 'east fresh-map send')
    return cases


def observe(root):
    cases = vectors()
    rows = capture_fixture(root, cases, 'ai.roleplay.ui.chat.DraftReceiptTest', render)
    return cases, rows


if __name__ == '__main__':
    with tempfile.TemporaryDirectory(prefix='rpa-drafts-') as tmp:
        cases, rows = observe(Path(tmp))
    from inspect_drafts import verify
    verify(cases, rows)
