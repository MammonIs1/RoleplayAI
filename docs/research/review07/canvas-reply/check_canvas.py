"""Run on a trusted HEAD. Generated test, local dispatcher and artificial data only."""
from pathlib import Path
import sys
import tempfile

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'middle-reply'))
import check_middle
from check import capture_fixture
from oracle import require


def render(root):
    code = check_middle.render(root)
    ui = root / 'app/src/main/java/ai/roleplay/ui'
    chat = (ui / 'chat/ChatScreen.kt').read_text()
    nav = (ui / 'RoleplayRoot.kt').read_text()
    screen = (ui / 'canvas/CanvasScreen.kt').read_text()
    renderer = (ui / 'components/rendering/FoldableMarkdown.kt').read_text()

    def block(src, a, b):
        require(src.count(a) == src.count(b) == 1 and src.index(a) < src.index(b), (a, b))
        return src[src.index(a):src.index(b)]

    def line(src, tag):
        result, = [t.strip() for t in src.splitlines() if tag in t]
        return result

    def arg(key):
        return 'val ' + line(chat, key + ' = if (').rstrip(',')

    require(all(t in nav for t in ['"canvas/{convId}/{messageId}"', 'navController.navigate(Routes.canvas(convId, mid))',
            'CanvasScreen(container, convId, messageId, onBack = { navController.popBackStack() })']) and
            all(t in chat for t in ['menuFor = msg', 'menuFor?.let { msg ->', 'showActions && !msg.isUser',
                'onOpenCanvas != null) ActionIconButton(Icons.Filled.OpenInNew, "在画布中打开", onOpenCanvas)',
                'if (msg.isUser) {', 'msg.content, seed, citationLookup = citationLookup,',
                'messageScope = messageScope, onFormSubmit = onFormSubmit,', 'else "chat:${msg.messageId}:${msg.versionId}"',
                'val listState = rememberLazyListState()', 'items(daySeparated, key =', 'if (hasOlder) {']) and
            'c.isNullOrBlank() -> Text(' in screen and '（消息暂无内容）' in screen and
            'if (citationLookup != null && page.mayHaveRefs)' in renderer and
            'BlockEvents(messageScope, parsed, planState, ready, onFormSubmit, seg.rawText, seg.blockSeed)' in renderer,
            'review canvas route, content, and return')

    menu = line(chat, 'MenuRow(Icons.Filled.OpenInNew, "在画布中打开",')
    condition, callback = menu.split(' MenuRow(')
    require(callback.count('onOpenCanvas(msg.messageId)') == 1, menu)
    imports, helper, scenario = (HERE / 'reader.kt').read_text().split('// Section\n')
    regen = block(code, '    fun regenerateMessage(', '    fun continueGeneration(')
    # Release the first accepted delta explicitly. Do not change tick/flush, store or retry logic.
    accept = 'streamSup.accept(c, r)'
    require(regen.count(accept) == 1, 'delta')
    for old, new in [
        ('class MiddleReplyTest {', 'class CanvasReplyTest {'),
        ('private val root = ', imports + '\nprivate val root = '),
        ('    val messageStore = RoomMessageStore(database.messageDao(), database, statsDao, database.promptDao())',
         '''    var tick = 123456000L
    var tie = false
    var gate: CountDownLatch? = null
    val messageStore = RoomMessageStore(database.messageDao(), database, statsDao, database.promptDao()) {
        if (tie) tick else ++tick
    }'''),
        (regen, regen.replace(accept, accept + '; container.gate?.let { check(it.await(12, TimeUnit.SECONDS)) }')),
        ('private suspend fun trial(wire:', helper + '\nprivate suspend fun trial(wire:'),
        ('    if (key.startsWith("holder-")) shell.setContent', '    shell.setContent'),
        (block(code, '    var discarded = false', '@OptIn(ExperimentalCoroutinesApi::class)\nclass MiddleReplyTest'), scenario),
        ('@@route@@', line(nav, 'fun canvas(')),
        ('@@shown@@', block(chat, '                    val regen = ', '                    Bubble(\n                        shown,')),
        ('@@icon@@', 'val ' + line(chat, 'showActions = !msg.').rstrip(',') + '\n    ' + arg('onOpenCanvas')),
        ('@@menu@@', condition + ' ({ ' + callback.split(', { ')[1].split(';')[0] + ' })'),
        ('@@args@@', '\n    '.join(arg(k) for k in ('citationLookup', 'messageScope', 'onFormSubmit'))),
        ('@@fold@@', block(renderer, 'fun FoldableMarkdown(', ') {\n    when (val page = rememberFoldPage')),
        ('@@read@@', block(screen, '    var version by remember(', '    Scaffold(').replace(
            '        loaded = true', '        loaded = true\n        complete.complete(Unit)')),
        ('@@call@@', line(screen, 'else -> FoldableMarkdown(').removeprefix('else -> ')),
        ('@@follow@@', line(chat, 'var followBottom by remember')),
        ('@@scroll@@', block(chat, '    val itemCount = messages.size', '    LaunchedEffect(listState) {')),
        ('@@items@@', block(chat, '            val daySeparated = remember(messages)', '            LazyColumn(modifier = Modifier.weight(1f), state = listState')),
    ]:
        require(code.count(old) == 1, old[:92])
        code = code.replace(old, new)
    require('@@' not in code and '.proceed(' not in code and 'dns(object : Dns' in code and
            code.count('LaunchedEffect(convId, messageId)') == 1 and code.count('complete.complete(Unit)') == 1,
            'review effect')
    return code


def vectors():
    cases = []

    def add(name, **kw):
        cases.append(dict(id=name, initial={}, **kw))

    for name in ('icon', 'menu', 'blank', 'empty', 'user', 'partial', 'notice', 'form', 'form-new-vm', 'form-no-ref'):
        add(name)
    for name in ('active', 'restored', 'late-version', 'late-east', 'late-delete', 'late-discard',
                 'late-tie', 'during-version', 'during-east', 'during-delete', 'during-discard', 'between-delete',
                 'between-version', 'between-east', 'missing-conversation'):
        add(name, revision=True)
    for name in ('during-update', 'late-update', 'missing-message', 'failure-conv', 'failure-rows', 'failure-versions'):
        add(name)
    for name in ('stream', 'stream-late', 'stream-cut'):
        add(name, answer='cut' if name == 'stream-cut' else 'ok')
    return cases


def observe(root):
    cases = vectors()
    return cases, capture_fixture(root, cases, 'ai.roleplay.ui.chat.CanvasReplyTest', render)


if __name__ == '__main__':
    with tempfile.TemporaryDirectory(prefix='canvas-reply-') as tmp:
        cases, rows = observe(Path(tmp))
        from verify_canvas import verify
        verify(cases, rows)
