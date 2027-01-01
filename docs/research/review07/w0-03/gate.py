"""Offline scope gate on a trusted, reviewed HEAD; run with python3 -B."""

import argparse
import json
from pathlib import Path
import sys
import tempfile

HERE = Path(__file__).resolve().parent
DB = HERE.parent / 'w0-09'
sys.path.insert(0, str(DB))
from check import capture_fixture
from oracle import require
import scope


def between(src, first, end):
    require(src.count(first) == src.count(end) == 1 and src.index(first) < src.index(end),
            f'review {first} .. {end}')
    return src[src.index(first):src.index(end)]


def observer(root):
    src = root / 'app/src/main/java/ai/roleplay'
    chat = (src / 'ui/chat/ChatScreen.kt').read_text()
    post = (src / 'domain/memory/PostTurnUpdater.kt').read_text()
    blocks = [
        ('private val _streamingContent =', 'var canRetryGeneration by'),
        ('private val _lastStatsLine =', 'private val _characterNames ='),
        ('private val _streamingSpeaker =', 'private val _characterAvatars ='),
        ('private val streamSup =', 'data class BranchUi('),
        ('private fun loadStatsLine()', '// W0-08 残留修复：'),
        ('private suspend fun runSingleAgentRound(', '    companion object {\n        internal fun levelLabel'),
    ]
    methods = '\n'.join(between(chat, a, b) for a, b in blocks)
    hook = 'keepFullBody = container.appSettings.diagKeepFullPrompts)'
    require(methods.count(hook) == 2, 'review role and agent build hooks')
    methods = methods.replace(hook, hook + '; afterBuild(b.messages)')
    update = between(post, '    data class Result(', '    companion object {')
    for token in ('fun sendUserMessage(', 'fun maybeAutoTitle(', 'fun CoroutineScope.autoGenerate(',
                  'routeGeneration(', 'messages.afterReply(', 'runAgentReply(', 'fun shouldRun(',
                  'provider.generate(extractionRequest('):
        require((methods + update).count(token) == 1, 'review ' + token)
    driver = (DB / 'probe.kt').read_text()
    imports = between(driver, 'import ai.roleplay.data.db.dao.*', 'private val root =')
    bridge = between(driver, 'private val root =', '// Restore scenario follows.')
    # Title and answer jobs may interleave reads. Never interleave lines of the private pipe.
    hook = 'fun call(op: String,'
    require(bridge.count(hook) == 1, 'review driver')
    bridge = bridge.replace(hook, '@Synchronized ' + hook)
    code = (HERE / 'probe.kt').read_text()
    for key, value in [('imports', imports), ('bridge', bridge), ('chat', methods), ('post', update),
                       ('root', json.dumps(str(root))), ('python', json.dumps(sys.executable))]:
        anchor = '@@' + key + '@@'
        require(code.count(anchor) == 1, 'review template: ' + key)
        code = code.replace(anchor, value.replace('$', r'\$') if key in ('root', 'python') else value)
    require('@@' not in code and '.proceed(' not in code and 'router.newProvider(' not in code,
            'review fixture and transport')
    return code


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    for name in ('self-test', 'observe', 'verify'):
        mode.add_argument('--' + name, action='store_true')
    parser.add_argument('--events', action='store_true', help='include normalized synthetic wire bodies')
    args = parser.parse_args()
    scope.self_test()
    if args.self_test:
        return 0
    cases = scope.vectors()
    with tempfile.TemporaryDirectory(prefix='w0-03-') as tmp:
        rows = capture_fixture(Path(tmp), cases, 'ai.roleplay.ui.chat.ScopeGateTest', observer)
    passed = scope.evaluate(cases, rows, args.events)
    return 0 if args.observe or passed else 1


if __name__ == '__main__':
    try:
        raise SystemExit(main())
    except Exception as exc:
        print('INCOMPLETE:', exc, file=sys.stderr)
        raise SystemExit(2)
