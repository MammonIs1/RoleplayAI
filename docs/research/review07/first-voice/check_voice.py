"""Run only in a trusted tree. The observer, application and data meet in a disposable archive."""
from pathlib import Path
import sys
import tempfile

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'first-question'))
import check_first
from check import capture_fixture
from oracle import require


def block(src, a, b):
    require(src.count(a) == src.count(b) == 1 and src.index(a) < src.index(b), (a, b))
    return src[src.index(a):src.index(b)]


def line(src, tag):
    row, = [s.strip() for s in src.splitlines() if tag in s]
    return row


def render(root):
    code = check_first.render(root)
    src = root / 'app/src/main/java/ai/roleplay'
    chat = (src / 'ui/chat/ChatScreen.kt').read_text()
    panel = (src / 'ui/chat/ConversationSettingsPanel.kt').read_text()
    listing = (src / 'ui/chats/ChatsScreen.kt').read_text()
    post = (src / 'domain/memory/PostTurnUpdater.kt').read_text()
    avatar = (src / 'ui/components/AvatarImage.kt').read_text()
    require(all(k in chat for k in ['vm.bindCharacter(cid)', 'Text("和 $cname 开始"',
                'if (characterIds.isEmpty() && recentCharacters.isNotEmpty()) {',
                'else if (currentModelId == null)', 'onSetMode = { vm.setMode(it) }', 'vm.stopGeneration()',
                'AvatarImage(avatarUri, name,', 'avatarUri = msg.speakerId?.let { characterAvatars[it] }']) and
            all(k in listing for k in ['var selected by remember { mutableStateOf(setOf<String>()) }',
                'onClick = { mode = m }', 'onCreate(title.trim(), mode, selected.toList(), policy)',
                'vm.createConversationFull(title, mode, characterIds, policy)', 'title0.take(1),',
                'Text(name, style = MaterialTheme.typography.bodyMedium)', 'if (mode != ConversationMode.CHAT) {']) and
            'onClick = { onSetMode(m) }' in panel and 'ConversationMode.ROLEPLAY to' in panel,
            'review entry and projection wiring')
    # Observe suspension after each relevant read/write. Do not substitute its result.
    bind = block(chat, '    fun bindCharacter(', '    // ---- A1-P1-1 会话内搜索')
    passed = 'if (container.messageStore.branchMessages(bid).isEmpty()) {'
    require(bind.count(passed) == 1, 'review empty check')
    bind = bind.replace(passed, passed + '\n                container.afterEmpty(characterId)')
    follow = block(chat, '                        // 批次2：记忆候选接线',
                   '                    }\n                    if (content.isEmpty() && reasoning.isEmpty() && draftMid == null)')
    # Only Android logging is replaced in the post-turn call. Its body uses the same transport as the main request.
    follow = follow.replace('android.util.Log.', 'Log.')
    methods = block(post, '    data class Result(', '    companion object {')
    driver, _ = (root / 'driver.py').read_text().split('store.Session = First')
    with (root / 'voice.py').open('x') as out:
        out.write(driver + (HERE / 'receive.py').read_text())
    imports, services, scenario = (HERE / 'voice.kt').read_text().split('// Section\n')
    streaming = line(chat, 'item(key = "streaming") { Bubble(').split('Bubble(')[1]
    for old, new in [
        ('"driver.py"', '"voice.py"'), ('class FirstTest {', 'class FirstVoiceTest {'),
        ('private val root = ', imports + '\nprivate val root = '),
        ('private object Log {', 'private object Log { fun w(tag: String, message: String) = Unit;'),
        ('val roleplayPromptBuilder: RoleplayPromptBuilder get() = wire.unsupported("roleplay")', services),
        ('@@update@@', methods), ('fun resolveChain(id: String, maxHops: Int)', 'fun resolveChain(id: String, maxHops: Int = 4)'),
        ('val reply = wire.call("receive", request.url.host, body).getString("text")',
         'val reply = wire.call("receive", request.url.host, body)'),
        ('.body(reply.toResponseBody())', '.body(response(reply))'),
        ('    private val chatHistory = ChatHistory(', bind + line(chat, 'fun setMode(mode:') + '\n    private val chatHistory = ChatHistory('),
        ('                    }\n                    if (content.isEmpty() && reasoning.isEmpty() && draftMid == null)',
         follow + '                    }\n                    if (content.isEmpty() && reasoning.isEmpty() && draftMid == null)'),
        ('draftMid = ids.first; draftVid = ids.second',
         'draftMid = ids.first; draftVid = ids.second; container.flushed.complete(ids.second)'),
        (block(code, 'private suspend fun trial(wire:', '@OptIn(ExperimentalCoroutinesApi::class)\nclass FirstTest'), scenario),
        ('@@selected@@', line(listing, 'selected = if (c) selected + id')),
        ('@@canCreate@@', line(listing, 'enabled = mode == ConversationMode.CHAT').split(' = ', 1)[1].rstrip(',')),
        ('@@mode@@', block(listing, 'private fun modeLabel(mode:', '@Composable\nprivate fun CreateConversationDialog(')),
        ('@@name@@', line(chat, 'val name = msg.speakerName ?:')),
        ('@@fallback@@', line(avatar, 'name.trim().take(1)').rstrip(',')),
        ('@@visible@@', line(chat, 'val streamingVisible = ')),
        ('@@stream@@', streaming.split(', reasoningDurationMs = ')[0]),
        ('@@image@@', streaming.split('avatarUri = ')[1].split(') {}')[0]),
    ]:
        require(code.count(old) == 1, old[:85])
        code = code.replace(old, new)
    require('@@' not in code and 'proceed(' not in code and 'router.newProvider(' not in code and
            'dns(object : Dns' in code and code.count('provider.generate(extractionRequest(') == 1 and
            code.count('container.insertDelete.appendMessage(conversationId,') == 4, 'review transport and saves')
    return code


def vectors():
    cases = []

    def add(entry, picks='', *, auto=False, answer='whole', change='', switch='', hold=False):
        key = '-'.join(filter(None, (entry, picks, 'auto' if auto else '', answer, change, switch, 'held' if hold else '')))
        cases.append(dict(id=key, initial={}, entry=entry, picks=picks, extract=auto, answer=answer,
                          change=change, switch=switch, hold=hold))

    add('plain')
    add('plain', auto=True)
    add('cancel', 'N')
    for entry in ['pick', 'new']:
        for who in 'NSC':
            add(entry, who)
        for change in ('rename', 'missing', 'sameKey', 'silent'):
            add(entry, 'C', change=change)
        add(entry, 'C', auto=True)
        for result in ('stop', 'cut', 'whole'):
            add(entry, 'C', answer=result, hold=True, auto=True)
    add('pick', 'C', switch='ROLEPLAY', auto=True)
    add('new', 'C', switch='CHAT', auto=True)
    for pair in ['NS', 'SN', 'NSnN']:
        add('new', pair, auto=True)
    for entry in ['hidden', 'hiddenRP']:
        add(entry, 'S', auto=True)
    for race in ['double', 'twice', 'between', 'late']:
        add(race, 'N', auto=True)
    return cases


def observe(root):
    cases = vectors()
    return cases, capture_fixture(root, cases, 'ai.roleplay.ui.chat.FirstVoiceTest', render)


if __name__ == '__main__':
    import argparse
    import json
    import subprocess
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--stage', action='store_true', help='Include the offline browser experiment')
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix='first-voice-') as tmp:
        cases, rows = observe(Path(tmp))
        from verify_voice import verify, sample
        verify(cases, rows)
        if args.stage:
            subprocess.run(['node', HERE / 'stage.cjs'], input=json.dumps(sample(rows)), text=True, check=True, timeout=120)
