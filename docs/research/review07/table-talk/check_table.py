"""Two voices, one transcript. Only use a trusted checkout, synthetic cast and local transport."""
from pathlib import Path
import sys
import tempfile

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'first-voice'))
from check_voice import block, line, check_first, require, capture_fixture


def render(root):
    code = check_first.render(root)
    ui = root / 'app/src/main/java/ai/roleplay/ui'
    chat = (ui / 'chat/ChatScreen.kt').read_text()
    listing = (ui / 'chats/ChatsScreen.kt').read_text()
    require(all(s in listing for s in ['"round_robin" to "轮流"', '"director" to "导演"', '"fixed" to "固定"',
            'ConversationMode.ARENA to "对抗"', 'onCreate(title.trim(), mode, selected.toList(), policy)']) and
            all(s in chat for s in ['vm.runAgentRoundPublic()', 'vm::retryLastGeneration', '"${speaking} 正在发言…"',
            'vm.contextStatsLine.collectAsStateWithLifecycle()', 'contextStatsLine?.let { Text(it,',
            'avatarUri = msg.speakerId?.let { characterAvatars[it] }']), 'review screens')
    methods = block(chat, '    fun runAgentRoundPublic()', '    /** AR-27c：单 Agent 轮')
    methods += block(chat, '    private suspend fun generateAgentReply(', '    companion object {\n        internal fun levelLabel')
    prefix, _ = (root / 'driver.py').read_text().split('store.Session = First')
    with (root / 'table.py').open('x') as fp:
        fp.write(prefix + (HERE / 'receive.py').read_text())
    imports, services, scenario = (HERE / 'table.kt').read_text().split('// Section\n')
    for a, b in [
        ('"driver.py"', '"table.py"'), ('class FirstTest {', 'class TableTest {'),
        ('private val root = ', imports + '\nprivate val root = '),
        ('private object Log {', 'private object Log { fun w(tag: String, message: String): Nothing = error(message);'),
        ('val roleplayPromptBuilder: RoleplayPromptBuilder get() = wire.unsupported("roleplay")', services),
        ('val reply = wire.call("receive", request.url.host, body).getString("text")',
         'val reply = wire.call("receive", request.url.host, body, speaking())'),
        ('.code(200)', '.code(reply.getInt("status"))'),
        ('.body(reply.toResponseBody())', '.body(reply.getString("text").toResponseBody())'),
        ('    private val chatHistory = ChatHistory(', methods + '\n    private val chatHistory = ChatHistory('),
        ('error("group")', 'return runAgentRound(conv)'),
        ('planned.logs.forEach', '''container.wire.call("plan", JSONObject()
                .put("cast", characters.map { it.id })
                .put("candidates", agents.map { listOf(it.id, it.characterId, it.name) })
                .put("turns", planned.turns.map { it.agent.id }))
            planned.logs.forEach'''),
        ('val visible = ai.roleplay.domain.orchestrator.Orchestrator.visibleHistory(turn.agent, history)',
         '''val visible = ai.roleplay.domain.orchestrator.Orchestrator.visibleHistory(turn.agent, history)
                container.wire.call("visible", turn.agent.id, visible.map { listOf(it.role, it.speakerId.orEmpty(), it.content) })'''),
        (block(code, 'private suspend fun trial(wire:', '@OptIn(ExperimentalCoroutinesApi::class)\nclass FirstTest'), scenario + '\n'),
        ('@@selected@@', line(listing, 'selected = if (c) selected + id')),
        ('@@canCreate@@', line(listing, 'enabled = mode == ConversationMode.CHAT').split(' = ', 1)[1].rstrip(',')),
        ('@@name@@', line(chat, 'val name = msg.speakerName ?:')),
    ]:
        require(code.count(a) == 1, a[:80])
        code = code.replace(a, b)
    require('@@' not in code and 'proceed(' not in code and 'router.newProvider(' not in code and
            'dns(object : Dns' in code and 'container.providerRouter.newProvider(resolved).generate(' in code and
            code.count('target.append(container.insertDelete, output)') == 1, 'review transport and storage')
    return code


def vectors():
    cases = []

    def add(key, cast='NS', policy='fixed', *, link='', view='', suffix=False, miss='', pick=(), fail=0,
            blank=0, next_step='', switch='', mode='GROUP', model='d', same=False):
        cases.append(dict(id=key, initial={}, cast=cast, policy=policy, link=link, scope=view, suffix=suffix,
                          miss=miss, pick=list(pick), fail=fail, blank=blank, follow=next_step, change=switch,
                          mode=mode, model=model, same=same))

    add('fixed')
    add('swap', 'SN')
    add('clear', 'NL')
    add('no-model', miss='S')
    add('blank', blank=2)
    add('end', fail=2)
    add('repeat', fail=2, next_step='retry')
    add('open-again', fail=2, next_step='public')
    add('first-refused', fail=1, next_step='retry')
    add('start-over', next_step='public')
    add('rename', 'NL', switch='rename')
    add('switch', fail=2, next_step='retry', switch='relink')
    for scope in ('all', 'user', 'character', 'unspecified'):
        add('heard-' + scope, link='S', view=scope, suffix=True, fail=2, next_step='retry')
    add('same-first-n', 'NSL', same=True)
    add('same-first-s', 'SNL', same=True)
    for mode in ('GROUP', 'ARENA'):
        add('rotate-' + mode, 'NSL', 'round_robin', fail=2, next_step='retry', mode=mode)
    add('rotate-two', 'NS', 'round_robin', fail=2, next_step='retry')
    add('fixed-linked', 'NS', link='N')
    add('old-first', link='two')
    add('new-first', link='reverse')
    add('old-missing', link='two', miss='helper')
    for cast in ('NS', 'SN'):
        add('named-' + cast, cast, 'director', pick=['阿芜'])
    add('named-clear', 'NL', 'director', pick=['雪照'])
    add('named-old', 'NS', 'director', link='S', pick=['引航员'])
    add('named-card', 'NS', 'director', link='S', pick=['阿芜'])
    add('named-shadow', 'NL', 'director', link='shadow', pick=['雪照'])
    add('named-no-model', 'NS', 'director', pick=['阿芜'], model='')
    add('named-fail', 'NL', 'director', fail=1)
    add('named-again', 'NL', 'director', fail=2, pick=['雪照', '阿芜'], next_step='retry')
    return cases


def observe(root):
    cases = vectors()
    return cases, capture_fixture(root, cases, 'ai.roleplay.ui.chat.TableTest', render)


if __name__ == '__main__':
    import argparse
    import json
    import subprocess
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--stage', action='store_true', help='Also run the offline browser comparison')
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix='table-talk-') as tmp:
        cases, rows = observe(Path(tmp))
    from verify_table import verify, sample
    verify(cases, rows)
    if args.stage:
        subprocess.run(['node', HERE / 'stage.cjs'], input=json.dumps(sample(rows)), text=True, check=True, timeout=120)
