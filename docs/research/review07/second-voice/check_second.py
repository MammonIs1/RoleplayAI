"""Group actions on a completed turn. Trusted repository only. No device or live endpoint."""
from pathlib import Path
import sys
import tempfile

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'table-talk'))
import check_table
from check_table import block, line, require, capture_fixture


def render(root):
    code = check_table.render(root)
    src = root / 'app/src/main/java/ai/roleplay'
    chat = (src / 'ui/chat/ChatScreen.kt').read_text()
    app = (src / 'di/AppContainer.kt').read_text()
    require(all(s in chat for s in ['vm.switchVersion(msg.messageId, v.id);', 'enabled = !v.current,',
            'vm.ensureVersionPos(msg.messageId, msg.versionId)', 'if (streamingVisible) {',
            'if (showActions && !msg.isUser)', 'if (onContinue != null) ActionIconButton(',
            'if (onRegenerate != null) ActionIconButton(', 'vm::retryLastGeneration else null',
            'versionLabel = if (regen) null else vm.versionPos[msg.messageId]',
            'vm.runAgentRoundPublic() }, enabled = !isGenerating && !savingAgent']), 'review group actions')
    methods = (block(chat, '    fun regenerateMessage(', '    fun insertUserMessage(') +
               block(chat, '    data class VersionPos(', '    /** 版本箭头：按相对偏移切换'))
    imports, services, helpers, actions = (HERE / 'second.kt').read_text().split('// Section\n')
    driver, _ = (root / 'table.py').read_text().split('store.Session = Table')
    with (root / 'second.py').open('x') as out:
        out.write(driver + (HERE / 'receive.py').read_text())
    streaming = line(chat, 'item(key = "streaming") { Bubble(').split('Bubble(')[1]
    for a, b in [
        ('"table.py"', '"second.py"'), ('class TableTest {', 'class SecondTest {'),
        ('private val root = ', imports + '\nprivate val root = '),
        ('    var speaking: () -> String', block(app, '    fun regenerateUseCase(', '\n}') + '\n' + services + '    var speaking: () -> String'),
        ('.body(reply.getString("text").toResponseBody())', '.body(response(reply))'),
        ('    private val chatHistory = ChatHistory(', methods + '\n    private val chatHistory = ChatHistory('),
        ('private fun scene(vm:', helpers + '\nprivate fun scene(vm:'),
        ('@@visible@@', line(chat, 'val streamingVisible = ')),
        ('@@stream@@', streaming.split(', reasoningDurationMs = ')[0]),
        ('@@image@@', streaming.split('avatarUri = ')[1].split(') {}')[0]),
        ('@@shown@@', block(chat, '                    val regen = !msg.', '                    Bubble(\n')),
        ('@@name@@', line(chat, 'val name = msg.speakerName ?:')),
        ('@@regen@@', line(chat, 'val regen = !msg.')),
        ('@@actions@@', line(chat, 'showActions = !msg.').rstrip(',')),
        ('@@redo@@', line(chat, 'onRegenerate = if (!msg.').rstrip(',')),
        ('@@more@@', line(chat, 'onContinue = if (!msg.').rstrip(',')),
        ('.put("text", msg.content).put("version", msg.versionId)',
         '.put("text", msg.content).put("mid", msg.messageId).put("count", msg.versionCount)\n'
         '            .put("page", vm.versionPos[msg.messageId]?.let { versionPageLabel(it.cur, it.total) }.orEmpty()).put("version", msg.versionId)'),
        (block(code, '    when (change) {', '@OptIn(ExperimentalCoroutinesApi::class)\nclass TableTest'), actions + '\n'),
    ]:
        require(code.count(a) == 1, a[:90])
        code = code.replace(a, b)
    require('@@' not in code and 'proceed(' not in code and 'router.newProvider(' not in code and
            'dns(object : Dns' in code and code.count('container.regenerateUseCase(provider).writeVersion(') == 2 and
            methods.count('container.insertDelete.insertAgentMessage(') == 2, 'review writes and interception')
    return code


def vectors():
    cases = []

    def add(key, steps, cast='NL', *, link='', scope='', model='d', mode='GROUP', policy='fixed', result='ok'):
        cases.append(dict(id=key, initial={}, steps=(steps + ' open ask cold').split(), cast=cast,
                          mode=mode, policy=policy, model=model, link=link, scope=scope, suffix=bool(scope),
                          result=result, miss='', change='', same=False, pick=[], blank=0, fail=0))

    add('call', 'public')
    for action in ('redo', 'more'):
        add(action, action)
        add(action + '-twins', action, 'NS')
        add(action + '-reverse', action, 'SN')
        add(action + '-same-site', action, model='l')
        add(action + '-late-first', action, 'NS', link='N')
        add(action + '-helper', action, 'NS', link='S', scope='user')
        add(action + '-same-helper', action, 'NS', link='S', scope='user', model='x')
        add(action + '-arena', action, 'NSL', mode='ARENA', policy='round_robin')
        add(action + '-missing', action + ' retry', model='')
        add(action + '-reject', action + ' retry', result='reject')
        add(action + '-cut', action + ' retry', result='cut')
        add(action + '-stop', action, result='stop')
    add('switch-before', 'redo back more')
    add('switch-after', 'redo more back')
    add('switch-during', 'redo during')
    add('keep-both', 'redo more')
    add('redo-later', 'more redo')
    return cases


def observe(root):
    cases = vectors()
    return cases, capture_fixture(root, cases, 'ai.roleplay.ui.chat.SecondTest', render)


if __name__ == '__main__':
    import argparse
    import json
    import subprocess
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--stage', action='store_true', help='Run the offline design experiment too')
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix='second-voice-') as folder:
        examples, observations = observe(Path(folder))
    from verify_second import verify, sample
    verify(examples, observations)
    if args.stage:
        subprocess.run(['node', HERE / 'stage.cjs'], input=json.dumps(sample(observations)), text=True, check=True, timeout=120)
