"""Observe or gate W0-12 on a trusted, reviewed HEAD, never in the checkout."""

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


def between(text, start, end):
    if text.count(start) != 1 or text.count(end) != 1 or text.index(start) >= text.index(end):
        raise ValueError(f'review source anchors: {start} .. {end}')
    return text[text.index(start):text.index(end)]


def observer(root):
    # Reuse the literal rig, not the executable Markdown generator or its old assertions.
    raw = (HERE.parent / '18-attempt-probes.md').read_bytes()
    if sha256(raw).hexdigest() != TEMPLATE:
        raise ValueError('review changed harness')
    code = raw.decode().split("code = r'''", 1)[1].split("\n'''", 1)[0]
    src = root / 'app/src/main/java/ai/roleplay'
    chat = (src / 'ui/chat/ChatScreen.kt').read_text()
    router = (src / 'data/provider/ProviderRouter.kt').read_text()

    def sub(old, new):
        nonlocal code
        if code.count(old) != 1:
            raise ValueError(f'review harness anchor: {old}')
        code = code.replace(old, new)

    blocks = [
        ('private val _streamingContent =', 'var canRetryGeneration by'),
        ('private val _lastStatsLine =', 'private val _characterNames ='),
        ('private val _streamingSpeaker =', 'private val _characterAvatars ='),
        ('private val streamSup =', 'data class BranchUi('),
        ('private fun loadStatsLine()', '// W0-08 残留修复：'),
        ('private suspend fun runSingleAgentRound(', '    companion object {\n        internal fun levelLabel'),
    ]
    sub('import ai.roleplay.domain.runtime.RunStatus', '''import ai.roleplay.domain.runtime.RunStatus
import ai.roleplay.domain.runtime.ToolResult''')
    sub(between(code, '@@chat@@', '\n}\nclass R07RouteTest'),
        '\n'.join(between(chat, a, b) for a, b in blocks))
    sub('class R07RouteTest', 'class StopGapTest')
    sub(between(code, '@@extract@@', '    var canRetryGeneration=true'), '''
    val agentRunDao = FakeAgentRunDao()
    val citationRegistry = CitationRegistry(FakeRegistryDao(messageStore, agentRunDao))
    val searchToolRegistry = SearchToolRegistry(emptyList(), webFetcher = { error("unexpected fetch") })
    suspend fun runAgentRound(conv: ConversationRow): Unit = error("unexpected group")
    fun shouldRun() = false
    fun run(conversationId: String, history: List<ChatMessage>, characterId: String?, worldId: String?,
            modelConfigId: String?): ai.roleplay.domain.memory.PostTurnUpdater.Result = error("unexpected post-turn")
    lateinit var watch: StopGapTest.Watch
''')
    sub('"allEnabled"->listOf(KnowledgeFileEntity("d","通知.md",DOC))', '"allEnabled"->emptyList<KnowledgeFileEntity>()')
    sub('"getModelConfig"->configs[a!![0]]', '"getModelConfig"->{ watch.lookup(a!![0]); configs[a[0]] }')
    sub('OkHttpClient.Builder().addInterceptor', 'OkHttpClient.Builder().eventListenerFactory(watch).addInterceptor')
    sub('val (code,body)=respond(s,chain.call())', '''val (code,body)=respond(s,chain.call())
            watch.hit(chain.call(), code)''')
    dispatch = between(router, '        return when (r.protocol.lowercase())', '\n    /** 连通性测试：').rstrip()
    if not dispatch.endswith('\n    }') or 'defaultClient' in dispatch or dispatch.count('client') != 4:
        raise ValueError('review adapter/client dispatch')
    sub('@@provider@@', dispatch.removesuffix('\n    }'))
    sub('@@tests@@', (HERE / 'probe.kt').read_text())
    sub('@@dir@@', json.dumps(str(root)).replace('$', r'\$'))
    if '@@' in code or '.proceed(' in code or code.count('fun stopGeneration()') != 1:
        raise ValueError('review injection and local-only interceptor')
    return code


def capture(cases, root):
    repo = HERE.parents[3]
    if subprocess.check_output(['git', 'rev-parse', '--show-prefix'], cwd=repo, text=True).strip():
        raise ValueError('locate repository root first')
    rev = subprocess.check_output(['git', 'rev-parse', '--verify', 'HEAD'], cwd=repo, text=True).strip()
    print(f'HEAD {rev}', flush=True)
    with subprocess.Popen(['git', 'archive', rev], cwd=repo, stdout=subprocess.PIPE) as archive:
        subprocess.run(['tar', '-x', '-C', root], stdin=archive.stdout, check=True)
        if archive.wait():
            raise RuntimeError('archive failed')
    sdk = Path(os.environ.get('ANDROID_HOME') or '/root/android-sdk').resolve(strict=True)
    cls = 'ai.roleplay.ui.chat.StopGapTest'
    test = root / 'app/src/test/java/ai/roleplay/ui/chat/StopGapTest.kt'
    if (root / '.git').exists() or (root / 'events.json').exists():
        raise ValueError('expected a clean scratch archive')
    for path, text in [(test, observer(root)), (root / 'local.properties', f'sdk.dir={sdk}\n'),
                       (root / 'cases.json', json.dumps(cases))]:
        with path.open('x', encoding='utf-8') as out:
            out.write(text)
    subprocess.run(['./gradlew', '-q', '--offline', '--no-build-cache', '--max-workers=2',
                    ':app:testDebugUnitTest', '--tests', cls], cwd=root, check=True, timeout=480)
    xml = ET.parse(root / f'app/build/test-results/testDebugUnitTest/TEST-{cls}.xml').getroot()
    if ([t.get('name') for t in xml.findall('testcase')] != ['capture'] or
            any(int(xml.attrib[k]) for k in ['errors', 'failures', 'skipped'])):
        raise ValueError('missing or failed capture')
    return json.loads((root / 'events.json').read_text())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    for flag in ('self-test', 'observe', 'verify'):
        mode.add_argument('--' + flag, action='store_true')
    parser.add_argument('--events', action='store_true', help='also print the ordered observations')
    args = parser.parse_args()
    oracle.self_test()
    if args.self_test:
        return 0
    cases = oracle.vectors()
    with tempfile.TemporaryDirectory(prefix='w0-12-') as tmp:
        rows = capture(cases, Path(tmp))
    if args.events:
        for row in rows:
            print(json.dumps(row, sort_keys=True))
    passed = oracle.evaluate(cases, rows)
    return 0 if args.observe or passed else 1


if __name__ == '__main__':
    try:
        raise SystemExit(main())
    except Exception as exc:
        print(f'INCOMPLETE: {exc}', file=sys.stderr)
        raise SystemExit(2)
