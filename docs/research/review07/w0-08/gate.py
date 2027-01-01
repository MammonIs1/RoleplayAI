"""Offline search decisions on a trusted, reviewed HEAD. No keys, Android or network."""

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
import choices


def between(src, first, end):
    require(src.count(first) == src.count(end) == 1 and src.index(first) < src.index(end),
            f'review {first} .. {end}')
    return src[src.index(first):src.index(end)]


def once(src, old, new):
    require(src.count(old) == 1, 'review ' + old)
    return src.replace(old, new)


def observer(root):
    src = root / 'app/src/main/java/ai/roleplay'
    driver = (DB / 'probe.kt').read_text()
    chat = (src / 'ui/chat/ChatScreen.kt').read_text()
    settings = (src / 'ui/settings/ToolServicesScreen.kt').read_text()
    app = (src / 'di/AppContainer.kt').read_text()
    search = (src / 'domain/tools/SearchTool.kt').read_text()
    # Capture UI action bodies, not Compose, lifecycle or the Android dependency container.
    dialog = between(chat, 'private fun SearchInjectDialog(', '/** 视觉审查修复：按天分组')
    manual = between(dialog, 'val s = services.firstOrNull', '\n                },\n                enabled = query.')
    cancel = between(dialog, 'dismissButton = { TextButton(onClick = ', ' }) { Text("取消")')
    cancel = cancel.split('onClick = ')[1] + ' }'
    save = between(settings, 'val requestTmpl = JSONObject()', '\n                },\n                enabled = name.')
    editor = between(settings, 'private fun ServiceEditorDialog(', '    AlertDialog(\n        onDismissRequest = onDismiss,')
    fields = editor[editor.index('var name by remember'):].strip().splitlines()
    require(all(' by remember { mutableStateOf(' in x and x.endswith(') }') for x in fields), 'review editor state')
    edit = '\n'.join(x[:-3].replace(' by remember { mutableStateOf(', ' = ') for x in fields)
    vm = between(settings, '    data class UiState(', '    init { refresh() }') + between(
        settings, '    fun test(id:', '\n}\n\nclass ToolServicesViewModelFactory')
    # Use the production resolver, provider order and registry. WebFetcher is an injected sink.
    registry = between(app, '    val searchToolRegistry:', '    val characterDao by lazy')
    registry = once(registry, '}.getOrNull()\n                    },',
                    '}.getOrNull().also { resolved(it) }\n                    },')
    registry = once(registry, 'ai.roleplay.domain.tools.SearchExecutor().execute(', 'offline.execute(')
    manual = once(manual, 'SearchExecutor().execute(', 'offline.execute(')
    vm = once(vm, 'SearchExecutor().execute(', 'offline.execute(')
    # A test-only copy with a closed application interceptor; keep the stock URL checks,
    # request builder, cancellable Call, response read loop and parser. No real service.
    executor = between(search, 'class SearchExecutor {', '/**\n * W0-07 SSRF 防护')
    executor = once(executor, 'class SearchExecutor {', 'private class LocalExecutor(val rig: Rig) {')
    executor = once(executor, 'OkHttpClient.Builder()', 'OkHttpClient.Builder().addInterceptor { rig.receive(it) }')
    executor = once(executor, 'val req = buildRequest(service, apiKey, query)',
                    'val req = buildRequest(service, apiKey, query); rig.built(req)')
    executor = once(executor, 'val call = client.newCall(current)',
                    'val call = client.newCall(current); rig.note("call")')
    for anchor in ('services.firstOrNull()?.id', 'if (!running) onDismiss()', 'val q = query.trim()'):
        require(anchor in dialog, 'review ' + anchor)
    for anchor in ('apiKeyEnc = initial?.apiKeyEnc', 'keyInput.ifBlank { null }', 'authMode = authMode,'):
        require(anchor in save, 'review ' + anchor)
    code = (HERE / 'probe.kt').read_text()
    for key, value in [
        ('imports', between(driver, 'import ai.roleplay.data.db.dao.*', 'private val root =')),
        ('bridge', between(driver, 'private val root =', '// Restore scenario follows.')),
        ('executor', executor), ('vm', vm), ('registry', registry), ('manual', manual),
        ('cancel', cancel), ('editor', edit), ('save', save),
        ('root', json.dumps(str(root))), ('python', json.dumps(sys.executable)),
    ]:
        code = once(code, '@@' + key + '@@', value.replace('$', r'\$') if key in ('root', 'python') else value)
    for bad in ('@@', '.proceed(', 'SearchExecutor(', 'WebFetcher(', 'SecretCipher(', 'openConnection('):
        require(bad not in code, 'review isolation: ' + bad)
    require(code.count('OkHttpClient.Builder()') == code.count('.addInterceptor { rig.receive(it) }') == 1,
            'review offline boundary')
    return code


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    for name in ('self-test', 'observe', 'verify'):
        mode.add_argument('--' + name, action='store_true')
    parser.add_argument('--events', action='store_true', help='include normalized synthetic events')
    args = parser.parse_args()
    choices.self_test()
    if args.self_test:
        return 0
    cases = choices.vectors()
    with tempfile.TemporaryDirectory(prefix='w0-08-') as tmp:
        rows = capture_fixture(Path(tmp), cases, 'ai.roleplay.ui.chat.LookupGateTest', observer)
    passed = choices.evaluate(cases, rows, args.events)
    return 0 if args.observe or passed else 1


if __name__ == '__main__':
    try:
        raise SystemExit(main())
    except Exception as exc:
        print('INCOMPLETE:', exc, file=sys.stderr)
        raise SystemExit(2)
