"""Run only against trusted, reviewed HEAD. Never inject a test into a checkout."""

import argparse
from hashlib import sha256
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
from xml.etree import ElementTree as ET

import oracle


HERE = Path(__file__).resolve().parent
TEMPLATE = '759828bcd227c1af2018783041a724b2592efdcf64025e797bb3d02b7878a5be'


def between(src, start, stop):
    if src.count(start) != 1 or src.count(stop) != 1 or src.index(start) >= src.index(stop):
        raise ValueError(f'review extraction: {start} .. {stop}')
    return src[src.index(start):src.index(stop)]


def make_test(root):
    # Reuse the audited rig as a literal. Do not execute Python embedded in Markdown.
    raw = (HERE.parent / '18-attempt-probes.md').read_bytes()
    if sha256(raw).hexdigest() != TEMPLATE:
        raise ValueError('review the changed harness before using it')
    code = raw.decode().split("code = r'''", 1)[1].split("\n'''", 1)[0]
    src = root / 'app/src/main/java/ai/roleplay'
    chat = (src / 'ui/chat/ChatScreen.kt').read_text()
    router = (src / 'data/provider/ProviderRouter.kt').read_text()

    def sub(old, new):
        nonlocal code
        if code.count(old) != 1:
            raise ValueError(f'review hook: {old}')
        code = code.replace(old, new)

    # Extract complete production functions by unique declaration anchors, not line numbers.
    blocks = [
        ('private val _streamingContent =', 'var canRetryGeneration by'),
        ('private val _lastStatsLine =', 'private val _characterNames ='),
        ('private val _streamingSpeaker =', 'private val _characterAvatars ='),
        ('private val streamSup =', 'data class BranchUi('),
        ('private fun loadStatsLine()', 'fun stopGeneration()'),
        ('fun regenerateMessage(', 'fun insertUserMessage('),
    ]
    sub('@@chat@@', '\n'.join(between(chat, a, b) for a, b in blocks))
    sub('class R07RouteTest', 'class W0ProbeTest')
    sub('"allEnabled"->listOf(KnowledgeFileEntity("d","通知.md",DOC))', '"allEnabled"->emptyList<KnowledgeFileEntity>()')
    sub('"insertBuild"->null', '"insertBuild"->{ records.add(a!![0] as PromptBuildEntity);null }')
    sub('stats.reversed() else emptyList<Any>()', 'stats.reversed() else memories')
    sub('"allPresets","fieldsOf"', '"allPresets"->presets\n            "fieldsOf"')
    sub('    val roleplayPromptBuilder=RoleplayPromptBuilder(characterDao,worldDao,memoryDao,dao(),dao(),dao())', '''
    var presets = emptyList<PromptPresetEntity>()
    var memories = emptyList<MemoryEntity>()
    var note = ""
    val requests = CopyOnWriteArrayList<List<ChatMessage>>()
    val records = CopyOnWriteArrayList<PromptBuildEntity>()
    val roleplayPromptBuilder = RoleplayPromptBuilder(characterDao,worldDao,memoryDao,dao(),dao(),dao(),
        authorNoteProvider = { note })''')
    # No group, bound agent or post-processing actions in this contract.
    sub(between(code, '@@extract@@', '    var canRetryGeneration=true'), '''
    fun shouldRun() = false
    fun run(conversationId: String, history: List<ChatMessage>, characterId: String?, worldId: String?,
            modelConfigId: String?): ai.roleplay.domain.memory.PostTurnUpdater.Result = error("unexpected post-turn")
''')
    sub(between(code, '            check(declared.isEmpty())', '\n}\nclass W0ProbeTest'), '''
    fun runAgentRound(conv: ConversationRow): Unit = error("unexpected group")
    fun runSingleAgentRound(conv: ConversationRow, agent: AgentEntity, ctx: GenerationContext,
                            search: TurnSearch?): Unit = error("unexpected agent")''')
    dispatch = between(router, '        return when (r.protocol.lowercase())', '\n    /** 连通性测试：').rstrip()
    if not dispatch.endswith('\n    }') or 'defaultClient' in dispatch or dispatch.count('client') != 4:
        raise ValueError('review adapter/client dispatch')
    sub('@@provider@@', dispatch.removesuffix('\n    }').replace('return when', 'val actual = when') + '''
        return object : ModelProvider by actual {
            override fun stream(request: ChatRequest, onChunk: (String, String) -> Unit): StreamResult {
                requests.add(request.messages.toList())
                return actual.stream(request, onChunk)
            }
        }''')
    sub('@@tests@@', (HERE / 'probe.kt').read_text())
    sub('@@dir@@', json.dumps(str(root)).replace('$', r'\$'))
    if '@@' in code or '.proceed(' in code:
        raise ValueError('check substitution and offline interceptor')
    return code


def capture(cases, root):
    rev = subprocess.check_output(['git', 'rev-parse', '--verify', 'HEAD'], text=True).strip()
    print(f'HEAD {rev}', flush=True)
    with subprocess.Popen(['git', 'archive', rev], stdout=subprocess.PIPE) as archive:
        subprocess.run(['tar', '-x', '-C', root], stdin=archive.stdout, check=True)
        if archive.wait():
            raise RuntimeError('archive failed')
    sdk = Path(os.environ.get('ANDROID_HOME') or '/root/android-sdk').resolve(strict=True)
    cls = 'ai.roleplay.ui.chat.W0ProbeTest'
    test = root / 'app/src/test/java/ai/roleplay/ui/chat/W0ProbeTest.kt'
    if (root / '.git').exists() or (root / 'observed.json').exists():
        raise ValueError('expected a clean scratch archive')
    for path, text in [(test, make_test(root)), (root / 'local.properties', f'sdk.dir={sdk}\n'),
                       (root / 'cases.json', json.dumps(cases, ensure_ascii=False))]:
        with path.open('x', encoding='utf-8') as out:
            out.write(text)
    subprocess.run(['./gradlew', '-q', '--offline', '--no-build-cache', '--max-workers=2',
                    ':app:testDebugUnitTest', '--tests', cls], cwd=root, check=True)
    xml = ET.parse(root / f'app/build/test-results/testDebugUnitTest/TEST-{cls}.xml').getroot()
    if ([t.get('name') for t in xml.findall('testcase')] != ['capture'] or
            any(int(xml.attrib[k]) for k in ['errors', 'failures', 'skipped'])):
        raise ValueError('missing or failed capture')
    return json.loads((root / 'observed.json').read_text())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    for flag in ('self-test', 'observe', 'verify'):
        mode.add_argument('--' + flag, action='store_true')
    args = parser.parse_args()
    oracle.self_test()
    if args.self_test:
        return 0
    cases = oracle.vectors()
    with tempfile.TemporaryDirectory(prefix='w0-04-') as tmp:
        output = capture(cases, Path(tmp))
    passed = oracle.evaluate(cases, output)
    return 0 if args.observe or passed else 1


if __name__ == '__main__':
    try:
        raise SystemExit(main())
    except Exception as exc:
        print(f'INCOMPLETE: {exc}', file=sys.stderr)
        raise SystemExit(2)
