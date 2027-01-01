"""Isolated turn-handoff contract. No existing report, application, network or device input."""

import argparse
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile


HERE = Path(__file__).resolve().parent
REV = 'fba36befc784f55c7bc46b659b65ad8c83f77998395741e513513b9b96968111'
APP = '154b8631fe81f8d9c28a2cb173b16917593474b0942f9e11d22e2018ea83a137'
JARS = ('com.squareup.okhttp3/okhttp/4.12.0/*/okhttp-4.12.0.jar',
        'com.squareup.okio/okio-jvm/3.6.0/*/okio-jvm-3.6.0.jar',
        'org.jetbrains.kotlin/kotlin-stdlib/2.0.20/*/kotlin-stdlib-2.0.20.jar')


def run(*args, data=None, cwd=HERE):
    return subprocess.run(args, cwd=cwd, check=True, timeout=120, text=True,
                          stdout=subprocess.PIPE, input=data).stdout


def collect():
    if run('git', 'rev-parse', REV + ':app').strip() != APP:
        raise ValueError('wrong reference application tree')
    cache = Path(os.environ.get('GRADLE_USER_HOME', Path.home() / '.gradle'))
    jars = []
    for pattern in JARS:
        matches = list((cache / 'caches/modules-2/files-2.1').glob(pattern))
        if len(matches) != 1:
            raise ValueError('need exactly one cached ' + pattern)
        jars.append(str(matches[0].resolve()))
    with tempfile.TemporaryDirectory(prefix='turn-stop-') as out:
        run('javac', '-proc:none', '-cp', os.pathsep.join(jars), '-d', out, HERE / 'Window.java', cwd=out)
        lines = run('java', '-cp', os.pathsep.join([out, *jars]), 'Window', cwd=out).splitlines()
    return [line.split() for line in lines]


def reference():
    """Independent transcript grammar, including the canceled attempt's own S and H."""
    first = 'storedA N1 R1 S1 H1 E1 Y1:503'
    second = first + ' W1 U1 N2 R2 S2 H2 E2 Y2:503'
    success = second + ' W2 U2 N3 R3 S3 H3 E3 Y3:200 answer3'
    plans = {'zero': first, 'one': first + ' W1 U1 N2 R2 S2 H2 E2 Y2:200 answer2',
             'fail': second, 'two': success, 'remaining': success}
    suffix = ' I J explicitB storedB NB RB staleStop dropLate staleStart SB HB EB YB:200 answerB totals:'
    for name, control in plans.items():
        yield [name + '/go', *(control + suffix + ('0:1' if name in ('zero', 'fail') else '1:1')).split()]
        if name == 'zero':
            continue
        base, i = (second, 2) if name == 'two' else (first, 1)
        for cut, path in {
            'wait': 'T F K U@',
            'awake': 'U@ T F K',
            'made': 'U@ N# T F K C#',
            'registered': 'U@ N# R# T F C# K',
            'started': 'U@ N# R# S# T F C# K H# dropDuring E#! Y#:-1',
            'hit': 'U@ N# R# S# H# T F C# K dropDuring E#! Y#:-1',
            'overlap': 'U@ N# R# T S# F C# K H# dropDuring E#! Y#:-1',
        }.items():
            path = path.replace('@', str(i)).replace('#', str(i + 1))
            yield [name + '/' + cut, *(base + f' W{i} ' + path + suffix + '0:1').split()]


def verify(rows):
    expected = list(reference())
    if len(expected) != 33 or [r[:1] for r in rows] != [r[:1] for r in expected]:
        raise ValueError('missing, reordered, extra or duplicate case')
    for row, want in zip(rows, expected):
        if row != want:
            raise ValueError('wrong transcript: ' + want[0])


def challenge(rows):
    """Require refusal of missing / misplaced signals, not just aggregate totals."""
    def reject(bad):
        nonlocal count
        try:
            verify(bad)
        except ValueError:
            count += 1
            return
        raise ValueError('bad transcript admitted')

    count = 0
    reject(rows[:-1])
    reject(rows[:1] + rows[:-1])
    reject(rows[::-1])
    for i, row in enumerate(rows):
        def replace(r):
            reject(rows[:i] + [r] + rows[i+1:])
        for j in range(len(row)):
            replace(row[:j] + row[j+1:])
        if 'F' in row:
            for marker in ['N4', 'R4', 'S4', 'answer2', 'partial', 'explicitB']:
                j = row.index('F') + 1
                replace(row[:j] + [marker] + row[j:])
            # Keep the same counts: move a genuine start from before to after F.
            changed = row.copy()
            last = next(token for token in reversed(row[:row.index('F')]) if token.startswith('S'))
            changed.remove(last)
            changed.insert(changed.index('F') + 1, last)
            replace(changed)
    return count


def validate_stage(report, rows):
    layouts = {f'{look}-{width}' for look in ('day', 'night', 'press') for width in (390, 320, 640)}
    traces = report.pop('cases', {})
    if (traces != {layout: [r[0] for r in rows] for layout in layouts}
            or report.get('replays') != len(rows) * len(layouts)
            or report.get('points') != sum(len(r) - 1 for r in rows) * len(layouts)
            or report.get('requests') != 0 or set(report.get('pairs', {})) != layouts):
        raise ValueError('incomplete stage')
    for pair in report['pairs'].values():
        if len(pair) != 2 or not all(type(n) is int and 0 <= n <= len(rows) for n in pair):
            raise ValueError('wrong geometry count')


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--events', action='store_true')
    parser.add_argument('--stage', action='store_true', help='also run three offline layout probes')
    args = parser.parse_args()
    rows = collect()
    verify(rows)
    refused = challenge(rows)
    if args.events:
        for row in rows:
            print(*row)
    result = dict(scope='fixture-only', application='NOT_TESTED', control=5, stops=28,
                  rejected_mutations=refused, stage='NOT_RUN')
    if args.stage:
        report = json.loads(run('node', HERE / 'stage.cjs', data=json.dumps(rows)))
        validate_stage(report, rows)
        result['stage'] = report
    print(json.dumps(result, ensure_ascii=False))


if __name__ == '__main__':
    try:
        main()
    except (OSError, subprocess.SubprocessError, ValueError) as exc:
        sys.exit('REJECTED: ' + str(exc))
