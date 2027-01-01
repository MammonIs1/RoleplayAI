"""Offline CHAT observer. Use only a trusted checkout. All writes in a temporary archive."""
from pathlib import Path
import sys
import tempfile

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'saved-answer'))
import check_saved
from check import capture_fixture
from oracle import require


def render(root):
    code = check_saved.render(root)
    ui = root / 'app/src/main/java/ai/roleplay/ui'
    chat = (ui / 'chat/ChatScreen.kt').read_text()
    data = (ui / 'data/DataManageScreen.kt').read_text()
    container = (ui.parent / 'di/AppContainer.kt').read_text()

    def block(s, start, end):
        require(s.count(start) == s.count(end) == 1 and s.index(start) < s.index(end), (start, end))
        return s[s.index(start):s.index(end)]

    def line(tag, s=chat):
        found, = [t for t in s.splitlines() if tag in t]
        return found.strip()

    require(all(t in chat for t in ['if (onContinue != null) ActionIconButton(Icons.Filled.PlayArrow, "继续生成", onContinue)',
            'if (showActions && !msg.isUser)', 'IconButton(onClick = onClick, modifier = Modifier.size(34.dp))',
            '.combinedClickable(onClick = {}, onLongClick = onLongPress)', 'menuFor = msg',
            'if (onRegenerate != null) ActionIconButton(', 'TextButton(onClick = onRegenerate)',
            'if (!b.isMain && !b.active) { IconButton(onClick = { deleteBranchFor = b })',
            'onConfirm = { vm.deleteBranch(b.id);', 'vm.switchVersion(msg.messageId, v.id);',
            'if (!convLocked) MenuRow(Icons.Filled.Delete,', 'vm.deleteMessage(m.messageId)',
            'TextButton(onClick = { vm.undoDelete() })']) and
            all(t in data for t in ['if (orphanCount > 0) {', 'Button(onClick = { showRepairConfirm = true })',
                 'if (showRepairConfirm) {', 'dismissButton = { TextButton(onClick = { showRepairConfirm = false })',
                 'RefreshOnResume { vm.refreshCounts() }', '当前分支末尾。']), 'review action wiring')

    methods = (block(chat, '    private val messageScopes = ', '    // AR-34：消息和补齐后的引用快照') +
               block(chat, '    fun regenerateMessage(', '    fun insertUserMessage(') +
               block(chat, '    fun deleteMessage(', '    fun switchVersionRelative(') +
               block(chat, '    fun deleteBranch(', '    fun loadVersions('))
    repair = block(data, '    data class Counts(', '    fun exportTo(')
    menu = line('MenuRow(Icons.Filled.PlayArrow, "继续",')
    require(menu.count('vm.continueGeneration(msg.messageId)') == 1, 'menu')
    driver, _ = (root / 'meter.py').read_text().split('class Meter(First):')
    with (root / 'middle.py').open('x') as out:
        out.write(driver + (HERE / 'observe.py').read_text())
    helpers, setup, actions = (HERE / 'paths.kt').read_text().split('// Section\n')
    for old, new in [
        ('"meter.py"', '"middle.py"'), ('class SavedAnswerTest {', 'class MiddleReplyTest {'),
        ('private val root = ', 'import ai.roleplay.domain.agent.isAgentDraft\nimport ai.roleplay.domain.usecase.RegenerateUseCase\n'
                                'import android.net.Uri\nimport okio.buffer\nimport androidx.compose.runtime.mutableStateMapOf\nprivate val root = '),
        ('private object Log {', 'private object Log { fun w(tag: String, message: String): Nothing = error(message);'),
        ('if (result.has("abort")) throw IOException(result.getString("abort"))', '''if (result.has("abort")) {
            if (result.optBoolean("io")) throw IOException(result.getString("abort"))
            throw IllegalStateException(result.getString("abort"))
        }'''),
        ('    val statsDao = database.statsDao()', '''    val worldDao = database.worldDao()
    val knowledgeDao = database.knowledgeDao()
    val memoryDao = database.memoryDao()
    val statsDao = database.statsDao()
''' + block(container, '    fun regenerateUseCase(', '\n}')),
        ('            val reply = wire.call("receive", request.url.host, body).getString("text")',
         '            val reply = wire.call("receive", request.url.host, body)'),
        ('.body(reply.toResponseBody())', '.body(response(reply))'),
        ('    private val chatHistory = ChatHistory(', methods + '    private val chatHistory = ChatHistory('),
        ('private data class Bar(', helpers + '\nprivate data class Bar('), ('@@data@@', repair),
        ('@@count@@', line('val orphanCount = ', data)),
        ('@@regen@@', line('val regen = ')), ('@@visible@@', line('showActions = !msg.').rstrip(',')),
        ('@@continue@@', line('onContinue = if (!msg.').rstrip(',')),
        ('@@regenerate@@', line('onRegenerate = if (!msg.').rstrip(',')),
        ('@@menu@@', menu.split(' MenuRow(')[0] + ' ({ ' + menu.split(', { ')[1].split(';')[0] + ' }) else null'),
        ('@@partial@@', line('if (msg.partial && msg.id !=').removeprefix('if (').removesuffix(') {')),
        ('.put("stats", it.statsLine ?: "")', '.put("buttons", buttons(vm, it).names()).put("stats", it.statsLine ?: "")'),
        (block(code, '    if (c.getBoolean("backup")) {', '    val steps = c.getJSONArray("steps")'), setup),
        ('                "open" -> { check(y == null);', actions + '                "open" -> { check(y == null);'),
        ('@@confirm@@', line('vm.repairOrphans {', data)),
        ('    lateinit var x: Owner', '    var report = JSONObject()\n    lateinit var x: Owner'),
        ('== listOf("夜航", "夜航")', '== if (discarded) listOf("夜航") else listOf("夜航", "夜航")'),
        ('    var report = JSONObject()', '    var discarded = false\n    var report = JSONObject()'),
        ('.put("cache", x.vm.getDraft())', '.put("repair", report).put("cache", x.vm.getDraft())'),
    ]:
        require(code.count(old) == 1, old[:80])
        code = code.replace(old, new)
    require('@@' not in code and 'proceed(' not in code and 'dns(object : Dns' in code and
            code.count('vm.continueGeneration(') == 2 and code.count('vm.repairOrphans {') == 1 and
            code.count('vm::retryLastGeneration') == 1 and methods.count('container.insertDelete.insertAgentMessage(') == 2,
            'review methods')
    return code


def vectors():
    cases = []

    def add(name, steps='', tail='qa', **kw):
        cases.append(dict(id=name, initial={}, tail=tail, steps=(steps + ' fresh').split(), **kw))

    for tail in ('', 'q', 'x', 'qa', 'xa', 'qx', 'xx'):
        add('shape-' + (tail or 'end'), 'continue', tail)
    add('reverse-qa', 'continue', reverse=True)
    add('reverse-xx', 'continue', 'xx', reverse=True)
    add('menu', 'menu')
    add('single-repeat', 'continue continue', 'q')
    add('end-repeat', 'continue continue continue', '')
    add('end-ask', 'continue fresh revise send', '')
    add('one-ask', 'continue fresh revise send', 'q')
    add('unclicked', 'inspect')
    add('refuse', 'continue cancel')
    add('dismiss', 'continue dismiss inspect')
    add('io', 'continue again', io=True)
    add('retry', 'continue again')
    add('retry-east', 'continue east again')
    add('retry-other', 'continue east model again')
    add('retry-before', 'continue again repair fresh revise send')
    add('new-before', 'continue fresh revise send')
    add('redo', 'continue fresh continue repair fresh revise send')
    add('replace', 'continue regen fresh revise send')
    add('repair', 'continue fresh repair')
    add('repair-ask', 'continue fresh repair fresh revise send')
    add('repair-before', 'continue repair east revise send west')
    add('repair-after', 'continue east fresh repair fresh revise send west')
    add('repair-turn', 'continue east repair west revise send east')
    add('repair-other', 'continue east model repair revise send')
    add('repair-cold', 'continue east repair fresh inspect')
    add('repair-reapply', 'continue east repair inspect')
    add('cancel-east', 'continue east cancel revise send')
    add('delete-half', 'continue east repair fresh drop-half inspect revise send')
    add('delete-pair', 'continue east repair fresh drop-half drop-full inspect revise send')
    add('undo', 'continue east repair fresh drop-half undo revise send')
    add('resume-half', 'continue east repair fresh more-half')
    add('change-half', 'continue east repair fresh redo-half revise send')
    add('resume-full', 'continue east repair fresh more-full')
    add('stale-target', 'continue preview east confirm fresh revise send')
    add('stale-count', 'continue preview continue east confirm fresh revise send')
    add('resume-count', 'continue preview continue east confirm fresh revise send')
    add('empty', 'continue again inspect', answer='empty')
    add('empty-reopen', 'continue inspect', answer='empty')
    add('cut-end', 'continue again', '', answer='cut')
    add('cut', 'continue east repair fresh revise send', answer='cut')
    add('reject-version', 'continue repair inspect', '', fault='version')
    add('reject-pin', 'continue fresh repair fresh revise send', 'q', fault='pin')
    add('lost-pin', 'continue fresh inspect revise send', 'q', fault='ack')
    add('keep', 'drop-question fresh east inspect fresh revise send')
    add('discard', 'drop-question fresh east discard fresh inspect fresh revise send')
    add('discard-cancel', 'drop-question fresh east discard fresh cancel fresh revise send')
    add('discard-repair', 'drop-question fresh east discard fresh repair fresh revise send')
    add('discard-revision', 'regen restore drop-question fresh east model discard fresh repair fresh revise send')
    add('discard-mixed', 'continue drop-question fresh east discard fresh repair fresh revise send')
    return cases


def observe(root):
    cases = vectors()
    return cases, capture_fixture(root, cases, 'ai.roleplay.ui.chat.MiddleReplyTest', render)


if __name__ == '__main__':
    with tempfile.TemporaryDirectory(prefix='middle-reply-') as tmp:
        cases, rows = observe(Path(tmp))
        from verify_middle import verify
        verify(cases, rows, Path(tmp))
