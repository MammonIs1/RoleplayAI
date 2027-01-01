"""First question, private JVM + SQLite experiment. Run with python3 -B on a trusted HEAD."""
import json
from pathlib import Path
import sys
import tempfile

HERE = Path(__file__).resolve().parent
DB = HERE.parent / 'w0-09'
sys.path.insert(0, str(DB))
from check import capture_fixture
from oracle import require


def render(root):
    src = root / 'app/src/main/java/ai/roleplay/ui'
    chat = (src / 'chat/ChatScreen.kt').read_text()
    panel = (src / 'chat/ConversationSettingsPanel.kt').read_text()
    listing = (src / 'chats/ChatsScreen.kt').read_text()
    providers = (src / 'settings/ProvidersScreen.kt').read_text()
    edit = (src / 'settings/ModelEditScreen.kt').read_text()
    resume = (src / 'components/RefreshOnResume.kt').read_text()
    app = (src.parent / 'di/AppContainer.kt').read_text()

    def block(s, start, end):
        require(s.count(start) == s.count(end) == 1 and s.index(start) < s.index(end), (start, end))
        return s[s.index(start):s.index(end)]

    def line(s, tag):
        matched, = [t for t in s.splitlines() if tag in t]
        return matched.strip()

    # If the navigation, collection or resume wiring changes the harness must also change.
    require('RefreshOnResume' not in chat and 'showModelPicker = true' not in chat and
            sum('onOpenProviders' in l for l in chat.splitlines() if not l.lstrip().startswith('//')) == 3 and
            'onAction = onOpenProviders,' in chat and
            'onOpenProviders' not in panel and 'onSetModel(opt.id)' in panel and
            'vm.setModelConfig(it)' in chat and 'onRetry = if (vm.canRetryGeneration)' in chat and
            'val modelOptions by vm.modelOptions.collectAsStateWithLifecycle()' in chat and
            'RefreshOnResume { vm.refresh() }' in listing and 'RefreshOnResume { vm.refresh() }' in providers,
            'review return paths')
    base, _ = (DB / 'probe.kt').read_text().split('// Restore scenario follows.\n')
    names = 'stats prompt character agent provider world memory relationship knowledge tool agentRun registry'.split()
    daos = ''.join(f'    override fun {n}Dao() = {n[0].upper() + n[1:]}Dao_Impl(this)\n' for n in names)
    imports, rig = (HERE / 'return.kt').read_text().split('// Scenario\n')
    code = base + rig
    # Extract the ordinary unbound path. Fail closed if another mode/agent is exercised.
    methods = block(chat, '    private val chatHistory = ChatHistory(', '    /** A1-P1-5：空态 chips 绑角色')
    methods = methods.replace('var canRetryGeneration by mutableStateOf(true)', 'var canRetryGeneration = true')
    methods = methods.replace('return runAgentRound(conv)', 'error("group")').replace(
        'return runSingleAgentRound(conv, route.agent, ctx, search)', 'error("agent")')
    # Post-turn extraction off. No memory, other models or external tools in this experiment.
    post = block(methods, '                        // 批次2：记忆候选接线',
                 '                    }\n                    if (content.isEmpty() && reasoning.isEmpty() && draftMid == null)')
    methods = methods.replace(post, '')
    methods += '\n'.join(line(chat, t) for t in ['fun setModelConfig(', 'fun retryLastGeneration()'])
    observer = block(resume, '        var firstResume', '        onDispose {')
    title = block(listing, '                    val q = query.trim()', '                    if (visible.isEmpty()')
    with (root / 'driver.py').open('x') as out:
        out.write((HERE / 'driver.py').read_text())
    for anchor, value in [
        ('package ai.roleplay.ui.data', 'package ai.roleplay.ui.chat'),
        ('private val root = ', imports + '\nprivate val root = '),
        (': RoomDatabase() {', ': AppDatabase() {'),
        ('    fun messageDao():', daos + '    override fun messageDao():'),
        ('override val transactionExecutor: Executor = Executor { it.run() }', '''var hold = false
    var waiting: Runnable? = null
    override val transactionExecutor: Executor = Executor {
        if (hold) { check(waiting == null); waiting = it } else it.run()
    }'''),
        ('    fun call(op:', '    @Synchronized fun call(op:'), ('"store.py"', '"driver.py"'),
        ('@@root@@', json.dumps(str(root)).replace('$', r'\$')),
        ('@@python@@', json.dumps(sys.executable).replace('$', r'\$')),
        ('@@cache@@', line(app, 'val draftCache = ')), ('@@observer@@', observer),
        ('@@list@@', block(listing, '    private val _state = MutableStateFlow(', '    fun renameConversation(')),
        ('@@flag@@', block(listing, 'private fun convFlag(', '// 批次3阶段1：菜单项')),
        ('@@convtitle@@', listing[listing.index('private fun convTitle('):]), ('@@visible@@', title),
        ('@@providers@@', block(providers, '    private val _state = MutableStateFlow(', '    fun deleteModelConfig(')),
        ('@@edit@@', block(edit, '    private val _config = ', '    /** 实测探测：') +
         block(edit, '    fun load() {', '\n}\n\nclass ModelEditViewModelFactory')),
        ('@@chat@@', methods), ('@@send@@', block(chat, '    fun sendInput() {', '    // 点击和追加在同一 UI 事件完成')),
        ('@@enabled@@', line(chat, 'else { FilledIconButton(onClick = { sendInput() }').split('enabled = ')[1].split(', modifier')[0]),
        ('@@label@@', block(chat, '    val currentOption = modelOptions.firstOrNull', '    val clipboard = LocalClipboardManager.current')),
        ('@@empty@@', line(chat, '} else if (messages.isEmpty() && !isGenerating)').split('if (')[1].split(') {')[0]),
    ]:
        require(code.count(anchor) == 1, anchor)
        code = code.replace(anchor, value)
    require('@@' not in code and '.proceed(' not in code and 'router.newProvider(' not in code and
            code.count('container.providerRouter.newProvider(resolved)') == 2, 'transport')
    return code


A = '北厅八点入场，几点开演？'
B = '散场走哪扇门？'


def vectors():
    rows = []

    def add(name, steps='', title='夜场', **kw):
        rows.append(dict(id=name, initial={}, title=title, steps=steps.split(), first=A, other=B, **kw))

    for case in ('cancel-create', 'archived', 'filter', 'twins'):
        add(case, title='')
    add('branch-fault', 'send', title='')
    add('cancel-setup', 'cancel')
    add('provider-only', 'provider')
    add('retain', 'add')
    add('null-choice', 'add unselect select send')
    add('stopped', 'add reopen select stop other send')
    add('stopped-alone', 'add reopen select stop')
    add('retained-retry', 'add send select retry')
    add('retained-close', 'add send select close')
    add('retained-retype', 'add send select close first send')
    add('retained-other', 'add send select other send')
    add('different-draft', 'add send select other retry')
    add('same-process', 'add reopen select send')
    add('no-restoration', 'add cold select')
    add('stored-cold', 'send via-settings cold select other send')
    add('stored-return', 'send via-settings reopen select other send')
    add('stored-retype', 'send via-settings reopen select first send')
    add('stored-alone', 'send via-settings reopen select')
    add('disabled', 'off send select retry')
    add('fallback', 'backup send select retry')
    add('rename', 'add reopen select rename send')
    add('default-title', 'add send select other send back', title='')
    add('title-remount', 'add send select other send remount', title='')
    add('default-retry', 'add send select retry', title='')
    add('default-fallback', 'backup reopen select send', title='')
    add('default-first', 'add reopen select send', title='')
    add('write-fault', 'send')
    return rows


def observe(root):
    cases = vectors()
    results = capture_fixture(root, cases, 'ai.roleplay.ui.chat.FirstTest', render)
    return cases, results


if __name__ == '__main__':
    with tempfile.TemporaryDirectory(prefix='first-question-') as tmp:
        cases, results = observe(Path(tmp))
    from outcome import assess
    assess(cases, results)
