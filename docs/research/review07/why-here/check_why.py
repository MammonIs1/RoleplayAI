"""Read the two panels after real actions in an isolated synthetic group. Trusted repo only."""
import argparse
import json
from pathlib import Path
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'second-voice'))
import check_second
from check_second import block, capture_fixture, require


def render(root):
    code = check_second.render(root)
    chat = (root / 'app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt').read_text()
    require(all(s in chat for s in ['vm.loadContextPreview()', 'vm.loadInspector()', 'Text("最终发送（节选）"',
                'ins.finalMessages.takeLast(6)', 'content.take(200)', 'Text(r.preview,', 'm.details.forEach',
                'contextStatsLine?.let { Text(it,', 'ins.truncations.forEach', 'ins.modules.forEach']), 'review panels')
    methods = block(chat, '    fun loadContextPreview()', '    fun runAgentRoundPublic()')
    panel, world = (HERE / 'readback.kt').read_text().split('// Section\n')
    for a, b in [
        ('class SecondTest {', 'class PanelTest {'),
        ('"second.py"', '"receiver.py"'),
        ('    val agentRunDao = database.agentRunDao()', '    val promptDao = database.promptDao()\n    val agentRunDao = database.agentRunDao()'),
        ('    fun runAgentRoundPublic()', methods + '    fun runAgentRoundPublic()'),
        ('private fun scene(vm:', panel + '\nprivate fun scene(vm:'),
        ('    for ((i, ch) in "NSL".withIndex()) {', world + '\n    for ((i, ch) in "NSL".withIndex()) {'),
        ('null, model, null, "暗记$id"', 'if (id == "S") "w" else null, model, null, "暗记$id"'),
        ('"character", "user" ->', '"assistant", "character", "user" ->'),
        ('    fun frame(stage: String) {', '    suspend fun frame(stage: String) {'),
        ('stage, scene(current.vm)', 'stage, scene(current.vm).put("panels", readPanels(current.vm))'),
        ('draft.type("下一班船呢？")', 'draft.type(c.getString("question"))'),
        ('val original = current.vm.window.value.messages[2]', 'val original = current.vm.window.value.messages[c.getInt("target")]'),
    ]:
        require(code.count(a) == 1, a)
        code = code.replace(a, b)
    require('proceed(' not in code and 'router.newProvider(' not in code and 'dns(object : Dns' in code and
            'val diagKeepFullPrompts = false' in code and 'keepFullBody = true' not in code, 'review privacy')
    # Change only the fixture response for the first speaker, never the derived prompt or panel rows.
    driver = (root / 'second.py').read_text()
    a = '        calls.append(dict(host=host, body=body, speaking=speaking,'
    require(driver.count(a) == 1, 'review transport')
    with (root / 'receiver.py').open('x') as f:
        f.write(driver.replace(a, '        if n == 1:\n            store.require(host == "n.invalid")\n'
                                  '            answer = self.case["line"]\n' + a))
    return code


def vectors():
    out = []

    def add(key, steps='', *, scope='all', line='我见紫帆了。', tail='撤回八点。改九点。', pad=0,
            fail=0, result='ok', model='d', target=2, suffix=False, enabled=True):
        out.append(dict(id=key, steps=steps.split() + ['cold'], scope=scope, initial={}, mode='GROUP',
                        cast='NS', link='S', policy='fixed', suffix=suffix, model=model, fail=fail, blank=0,
                        same=False, miss='', change='', pick=[], result=result, target=target, line=line,
                        question='下一班船呢？' + '甲' * pad, tail=tail, enabled=enabled))

    add('both', 'open ask')
    add('other-time', 'open ask', tail='维持八点。撤九点。')
    add('disabled', enabled=False)
    add('no-word', line='我见白帆了。')
    add('scope', 'open ask', scope='user')
    add('scope-edge', 'open ask', scope='user', suffix=True)
    add('all-edge', 'open ask', suffix=True)
    add('past-preview', line='风'*80 + '我见紫帆了。')
    add('past-control', line='风'*80 + '我见白帆了。')
    add('eighth', 'ask public public')
    add('ninth', 'ask ask public')
    add('ninth-no-user', 'ask ask public', scope='assistant')
    add('ninth-no-peer', 'ask ask public', scope='user')
    add('denied', 'open', fail=2, target=1)
    add('again', 'retry open', fail=2, target=1)
    add('no-route', 'redo open', model='')
    add('redo-denied', 'redo open', result='reject')
    add('more', 'more open ask')
    add('same-station', 'more open ask', model='x', scope='user')
    add('replace', 'redo open ask', target=1)
    add('back-first', 'redo back ask open', target=1)
    add('back-last', 'redo ask back open', target=1)
    for pad in [2309, 2310, 2311, 2323, 2324, 2325, 2332, 2333, 2390]:
        add('pad-' + str(pad), pad=pad)
    add('heavy', tail='潮'*801)
    return out


def observe(root):
    cases = vectors()
    return cases, capture_fixture(root, cases, 'ai.roleplay.ui.chat.PanelTest', render)


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('--stage', action='store_true', help='Also compare the offline reading designs')
    args = cli.parse_args()
    with tempfile.TemporaryDirectory(prefix='why-here-') as folder:
        cases, rows = observe(Path(folder))
    from judge import verify
    data = verify(cases, rows)
    if args.stage:
        subprocess.run(['node', HERE / 'stage.cjs'], input=json.dumps(data), text=True, check=True, timeout=120)
