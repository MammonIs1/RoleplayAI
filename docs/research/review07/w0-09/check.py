"""W0-09: run only on a trusted, reviewed HEAD. No device, no user backup."""

import argparse
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
from xml.etree import ElementTree as ET

import oracle


HERE = Path(__file__).resolve().parent


def observer(root, edits, auto=False):
    ui = root / 'app/src/main/java/ai/roleplay/ui'
    code = (HERE / 'probe.kt').read_text()

    def block(src, start, end):
        if src.count(start) != 1 or src.count(end) != 1 or src.index(start) >= src.index(end):
            raise ValueError(f'review VM anchors: {start} .. {end}')
        return src[src.index(start):src.index(end)]

    if auto:
        src = (ui.parent / 'domain/memory/PostTurnUpdater.kt').read_text()
        methods = block(src, '    data class Result(', '    companion object {')
        calls = ('fun shouldRun(', 'fun run(', 'fun applyRelationships(', 'fun applyStates(',
                 'provider.generate(', 'memoryEngine.commitExtracted(')
        code, _ = code.split('// Restore scenario follows.\n')
        imports, scenario = (HERE / 'auto.kt').read_text().split('// Automatic scenario follows.\n')
        code = code.replace('private val root = ', imports + '\nprivate val root = ') + scenario
    elif edits:
        mem = (ui / 'memory/MemoryScreens.kt').read_text()
        world = (ui / 'world/WorldScreens.kt').read_text()
        people = (ui / 'characters/CharactersScreens.kt').read_text()
        methods = '\n'.join([
            block(mem, '    fun saveMemory(', '    fun deleteMemory('),
            block(mem, '    fun togglePin(', '    /** 关系维度保存'),
            block(world, '    fun saveState(', '    fun deleteState('),
            block(people, '    fun saveField(', '    fun deleteField('),
            block(people, '    fun toggleFieldFlag(', '\n}\n\nclass CharactersViewModelFactory'),
        ])
        calls = ('fun saveMemory(', 'fun togglePin(', 'fun saveState(', 'fun saveField(', 'fun toggleFieldFlag(')
        code, _ = code.split('// Restore scenario follows.\n')
        code += (HERE / 'edits.kt').read_text()
    else:
        src = (ui / 'data/DataManageScreen.kt').read_text()
        methods = '\n'.join([
            block(src, '    data class Counts(', '    init { refreshCounts() }'),
            block(src, '    fun previewImport(', '    // ---------- 导出'),
            block(src, '    private suspend fun importRoot(', '\n}\n\nclass DataViewModelFactory'),
        ])
        calls = ('fun confirmImport(', 'fun cancelImport(', 'fun importFrom(',
                 'container.database.withTransaction {')
    for call in calls:
        if methods.count(call) != 1:
            raise ValueError(f'review capture of {call}')
    for anchor, value in [('@@methods@@', methods), ('@@root@@', str(root)),
                          ('@@python@@', sys.executable)]:
        if code.count(anchor) != 1:
            raise ValueError(anchor)
        code = code.replace(anchor, value if anchor == '@@methods@@' else
                            json.dumps(value, ensure_ascii=False).replace('$', r'\$'))
    return code


def capture(root, cases, edits=False, auto=False):
    name = 'AutoGateTest' if auto else 'EditGateTest' if edits else 'RestoreGateTest'
    return capture_fixture(root, cases, 'ai.roleplay.ui.data.' + name,
                           lambda path: observer(path, edits, auto))


def capture_fixture(root, cases, fqcn, render):
    """Run a local observer with the v14 driver. Shared by W0-09 and W0-03."""
    repo = HERE.parents[3]
    if subprocess.check_output(['git', 'rev-parse', '--show-prefix'], cwd=repo).strip():
        raise ValueError('review project root')
    rev = subprocess.check_output(['git', 'rev-parse', '--verify', 'HEAD'], cwd=repo, text=True).strip()
    print('HEAD', rev, flush=True)
    with subprocess.Popen(['git', 'archive', rev], cwd=repo, stdout=subprocess.PIPE) as archive:
        subprocess.run(['tar', '-x', '-C', root], stdin=archive.stdout, check=True)
        if archive.wait():
            raise RuntimeError('git archive failed')
    sdk = Path(os.environ.get('ANDROID_HOME') or '/root/android-sdk').resolve(strict=True)
    test = root / 'app/src/test/java' / (fqcn.replace('.', '/') + '.kt')
    test.parent.mkdir(exist_ok=True, parents=True)
    if (root / '.git').exists() or (root / 'events.json').exists():
        raise ValueError('expected a fresh scratch tree')
    for path, data in [(test, render(root)), (root / 'local.properties', f'sdk.dir={sdk}\n'),
                       (root / 'store.py', (HERE / 'store.py').read_text()),
                       (root / 'cases.json', json.dumps(cases, ensure_ascii=False))]:
        with path.open('x', encoding='utf-8') as out:
            out.write(data)
    run = subprocess.run(['./gradlew', '-q', '--offline', '--no-build-cache', '--max-workers=2',
                          ':app:testDebugUnitTest', '--tests', fqcn], cwd=root, timeout=480)
    report = root / f'app/build/test-results/testDebugUnitTest/TEST-{fqcn}.xml'
    if report.exists():
        suite = ET.parse(report).getroot()
        if ([t.get('name') for t in suite.findall('testcase')] != ['capture'] or
                any(int(suite.attrib[k]) for k in ['errors', 'failures', 'skipped'])):
            raise RuntimeError(f"capture failed: {suite.findtext('.//failure', '')[:1800]}"
                               f" {suite.findtext('system-err', '')[-900:]}")
    else:
        raise RuntimeError('missing capture report')
    run.check_returncode()
    return json.loads((root / 'events.json').read_text())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    for flag in ('self-test', 'observe', 'verify'):
        mode.add_argument('--' + flag, action='store_true')
    path = parser.add_mutually_exclusive_group()
    path.add_argument('--edits', action='store_true', help='manual edits instead of restore')
    path.add_argument('--auto', action='store_true', help='offline post-turn updates instead of restore')
    parser.add_argument('--events', action='store_true', help='include synthetic snapshots and SQL')
    args = parser.parse_args()
    if args.auto:
        import auto as suite
    elif args.edits:
        import edits as suite
    else:
        suite = oracle
    suite.self_test()
    if args.self_test:
        return 0
    cases = suite.vectors()
    with tempfile.TemporaryDirectory(prefix='w0-09-') as tmp:
        rows = capture(Path(tmp), cases, args.edits, args.auto)
    if args.auto:
        rows = [suite.stable(row) for row in rows]
    if args.events:
        for row in rows:
            print(json.dumps(row, sort_keys=True, ensure_ascii=False))
    passed = suite.evaluate(cases, rows)
    return 0 if args.observe or passed else 1


if __name__ == '__main__':
    try:
        raise SystemExit(main())
    except Exception as exc:
        print('INCOMPLETE:', exc, file=sys.stderr)
        raise SystemExit(2)
