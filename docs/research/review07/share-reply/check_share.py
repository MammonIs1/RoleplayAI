"""Private host experiment only. Run on a trusted checkout, against its committed app."""
from pathlib import Path
import sys
import tempfile

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'canvas-reply'))
import check_canvas
from check import capture_fixture
from oracle import require


def render(root):
    code = check_canvas.render(root)
    ui = root / 'app/src/main/java/ai/roleplay/ui'
    chat = (ui / 'chat/ChatScreen.kt').read_text()
    listing = (ui / 'chats/ChatsScreen.kt').read_text()

    def block(src, a, b):
        require(src.count(a) == src.count(b) == 1 and src.index(a) < src.index(b), (a, b))
        return src[src.index(a):src.index(b)]

    def line(src, tag):
        result, = [t.strip() for t in src.splitlines() if tag in t]
        return result

    def callback(src, end):
        launcher = block(src, '    val exportLauncher = ', end)
        require(launcher.count('ActivityResultContracts.CreateDocument("text/markdown")') == 1 and
                launcher.count('rememberLauncherForActivityResult(') == launcher.count('openOutputStream(uri)?.use') == 1,
                'review result contract')
        return '    val exportLauncher = register ' + launcher[launcher.index('{ uri ->'):]

    def click(src, start, end):
        action = block(src, start, end)
        require(action.count('exportLauncher.launch(') == 1, action)
        return action[:action.index('exportLauncher.launch(')].split('\n', 1)[1] + line(src, 'exportLauncher.launch(')

    def tap(method):
        # No replaced result. Leave query, branch choice, coroutine scopes and catch sites in place.
        for call, op in [('getConversation', 'conv'), ('branchMessagesWithContent', 'rows')]:
            start = 'container.messageStore.' + call + '('
            require(method.count(start) == 1, start)
            pos = method.index(')', method.index(start)) + 1
            method = method[:pos] + '.also { container.observe("' + op + '") }' + method[pos:]
        return method

    on_chat = callback(chat, '    var viewSearchContext by remember')
    require(on_chat.count('kotlinx.coroutines.MainScope().launch {') == 1 and
            'val title by vm.title.collectAsStateWithLifecycle()' in chat and
            'val exportContext = LocalContext.current' in listing and 'menuFor?.let { conv ->' in listing,
            'review click data')
    on_chat = on_chat.replace('MainScope().launch {', 'MainScope().launch {\n                    container.context.job.complete(coroutineContext.job)')
    imports, helpers, scenario = (HERE / 'delivery.kt').read_text().split('// Section\n')
    for old, new in [
        ('class CanvasReplyTest {', 'class ShareReplyTest {'),
        ('private val root = ', imports + '\nprivate val root = '),
        ('    var gate: CountDownLatch? = null', '''    var gate: CountDownLatch? = null
    lateinit var context: Target
    var observe: (String) -> Unit = {}'''),
        ('    fun rows(showArchived:', tap(block(listing, '    fun buildConversationMarkdown(', '    fun setArchived(')) + '    fun rows(showArchived:'),
        ('    fun regenerateMessage(', tap(block(chat, '    fun buildExportText(', '    fun regenerateMessage(')) + '    fun regenerateMessage('),
        (block(code, '// Stop at the renderer', 'private suspend fun trial(wire:'), helpers + '\n'),
        (block(code, '    app.tie = key ==', '@OptIn(ExperimentalCoroutinesApi::class)\nclass CanvasReplyTest'), scenario),
        ('createConversationFull("往返",', 'createConversationFull("夜航 / 往返",'),
        ('@@chat-result@@', on_chat), ('@@list-result@@', callback(listing, '    // 批次2：会话搜索')),
        ('@@remember@@', line(listing, 'var exportFor by remember')),
        ('@@chat-action@@', click(chat, 'DropdownMenuItem(text = { Text("导出为 Markdown")', '    }) { inner ->')),
        ('@@list-action@@', click(listing, 'MenuAction(Icons.Filled.Share, "分享导出",', 'MenuAction(Icons.Filled.Delete,')),
        ('@@shown@@', block(chat, '                    val regen = ', '                    Bubble(\n                        shown,')),
    ]:
        require(code.count(old) == 1, old[:100])
        code = code.replace(old, new)
    require('@@' not in code and 'proceed(' not in code and 'dns(object : Dns' in code and
            code.count('openOutputStream(uri)?.use') == 2 and code.count('exportLauncher.launch(') == 2,
            'review observer')
    return code


FENCES = {
    'open': '```js\n船次=7', 'closed': '```js\n船次=7\n```', 'short': '````js\n船次=7\n```',
    'tilde': '~~~js\n船次=7\n```', 'crlf': '```js\r\n船次=7\r\n', 'quote': '> ```js\n> 船次=7',
    'long': '````js\n船次=7\n`````', 'embedded': '````md\n```\n船次=7\n```\n````',
}


def vectors():
    common = ['base', 'cancel', 'retain', 'remount', 'recreate', 'remount-east', 'east', 'between-east',
              'new-title', 'between-edit', 'edit', 'same', 'update', 'update-after', 'delete', 'discard', 'repair',
              'rename', 'rename-recreate', 'collision', 'collision-agent', 'partial', 'stream', 'stream-end',
              'stream-cut', 'null', 'deny', 'write', 'close', 'shortened', 'clear-read', 'read-error']
    return [dict(id=f'{entry}-{op}', initial={}, op=op, entry=entry,
                 text=FENCES.get(op, '沿着西堤走，'), answer='cut' if op == 'stream-cut' else 'ok')
            for entry in ('chat', 'list') for op in common + list(FENCES) + (['clear-open'] if entry == 'chat' else [])]


def observe(root):
    cases = vectors()
    return cases, capture_fixture(root, cases, 'ai.roleplay.ui.chat.ShareReplyTest', render)


if __name__ == '__main__':
    with tempfile.TemporaryDirectory(prefix='share-reply-') as tmp:
        cases, rows = observe(Path(tmp))
        from verify_share import verify
        verify(cases, rows, FENCES)
