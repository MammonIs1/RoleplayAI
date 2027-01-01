"""Reproduce one reviewed baseline. No importing logs, no resuming, no credentials."""

import argparse
from collections import Counter
from hashlib import sha256
import json
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import sys
import tempfile
import time


HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
BASE = '8c32f6479f4f8f8349cdb83b91500142807714051e571b6a33e36deeef1d280c'
APP = '6228b71db07dc8f494392bc78396ac61dffc77c21726a84e01e08f3b6ba25e2a'
# Named coverage debts, not extra observations. No command-line override.
GAPS = {
    40: 'concurrent-stale-media', 41: 'all-parent-keys-and-media',
    48: 'all-interruption-points', 49: 'all-scope-and-writer-conflicts',
    51: 'per-source-grants-and-return', 65: 'pre-retrieval-and-all-copies',
    73: 'all-entries-and-lifecycle', 85: 'ownerless-consent',
    95: 'explicit-builtin-control', 114: 'independent-field-revocation',
    117: 'draft-recovery-and-group-turns', 130: 'static-only',
}
# Ordered vector IDs including the protocol axis for budget, not expected outcomes.
LAYOUT = {
    'restore': (31, '95ca08b4df27abed257c56c5721eef85bdd9357b9534701231460a4d41efb5a1'),
    'edits': (45, '7ec4c2388019cb35ce0c7c7a3a32d9bfd3ba992e3d59e15297239995aa8ca4c5'),
    'auto': (75, 'a6cf3207f3fdf87546923675e28de588c63d214b4800022284049ba2ada7d1e0'),
    'portrait': (26, '7dae95b8a3ab0fcd6b9f9cf9e7c7b8ec7e28d600385857cca5ec7dcf26da8631'),
    'scope': (83, '9b370257058f7e92bfae30c715d1fc1d1fd224aac05479e4f53ba7bd3291b8a9'),
    'budget': (128, '9f6ad6f5b13931c45b31b53a4e3c1bb735966575c60416d29bac49c8f6e854ee'),
    'search': (42, '6e5ef1d81c74f00b14b41eca624d42d6312debd5372f4b699f90a31ed9816c45'),
    'stop': (132, 'f7e727a3a68aaf27f8d2f43421ce73923d3579b4322858d86d738a26332ade9e'),
}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def signature(ids):
    return len(ids), sha256(json.dumps(ids).encode()).hexdigest()


def verify_part(name, mode, batch, packet, rc, expected):
    require(mode in ('observe', 'verify') and batch, 'invalid invocation')
    require(isinstance(packet, list) and len(packet) == 5 and packet[:4] == [name, BASE, mode, batch],
            'wrong suite, baseline, mode or batch')
    rows = packet[4]
    require(isinstance(rows, list) and len(rows) == expected[0] > 0, 'wrong sample count')
    require(all(isinstance(row, list) and len(row) == 2 and all(type(x) is str and x for x in row)
                for row in rows), 'malformed row')
    ids = [row[0] for row in rows]
    require(len(set(ids)) == len(ids) and signature(ids) == expected, 'wrong sample IDs or order')
    counts = Counter(row[1] for row in rows)
    allowed = {'PASS', 'UNKNOWN', 'REENTERED', 'STARTED', 'CREATED_ONLY', 'STATE', 'FRESH'} if name == 'stop' else (
        {'PASS', 'FAIL', 'UNKNOWN'} if name == 'budget' else {'PASS', 'FAIL'})
    require(counts.keys() <= allowed, 'unknown status')
    require(type(rc) is int and rc == int(mode == 'verify' and counts['PASS'] != len(rows)),
            'bad return code or inconsistent report')
    return counts


def merge(parts, mode, batch, layout):
    require(list(layout) == [key for key, _, _ in parts] and layout, 'missing, extra or repeated suite')
    total = Counter()
    for name, packet, rc in parts:
        total.update(verify_part(name, mode, batch, packet, rc, layout[name]))
    return total


def frozen_tree(root):
    # Only temporary metadata: old W0 scripts query HEAD relative to their own location.
    # Do not change the checkout, create any shared refs, or execute fixtures from the working tree.
    def git(*args):
        return subprocess.check_output(['git', *args], cwd=REPO, text=True).strip()

    require(git('rev-parse', '--show-object-format') == 'sha256', 'wrong object format')
    require(git('rev-parse', '--verify', BASE + '^{commit}') == BASE and
            git('rev-parse', BASE + ':app') == git('rev-parse', APP + ':app'), 'wrong candidate')
    objects = git('rev-parse', '--path-format=absolute', '--git-path', 'objects')
    git('init', '--quiet', '--template=', '--object-format=sha256', str(root))
    (root / '.git/objects/info').mkdir(exist_ok=True)
    (root / '.git/objects/info/alternates').write_text(objects + '\n')
    (root / '.git/HEAD').write_text(BASE + '\n')
    with subprocess.Popen(['git', 'archive', BASE, 'docs/research/review07'], cwd=root, stdout=subprocess.PIPE) as p:
        subprocess.run(['tar', '-x', '-C', root], stdin=p.stdout, check=True)
        require(p.wait() == 0, 'failed to extract frozen fixtures')
    shutil.copyfile(HERE / 'measure.py', root / 'measure.py')


def collect(root, mode, details):
    batch = secrets.token_hex(16)
    parts = []
    for name, expected in LAYOUT.items():
        start = time.monotonic()
        print('START', name, flush=True)
        p = subprocess.run([sys.executable, '-I', '-B', 'measure.py', name, mode, batch],
                           cwd=root, text=True, stdout=subprocess.PIPE)
        packet = json.loads(p.stdout)
        counts = verify_part(name, mode, batch, packet, p.returncode, expected)
        parts.append((name, packet, p.returncode))
        print(name, dict(counts), 'exit', p.returncode, f'{time.monotonic() - start:.1f}s', flush=True)
        if details:
            for label in sorted(counts):
                print(name, label, *(k for k, v in packet[4] if v == label), flush=True)
    return merge(parts, mode, batch, LAYOUT)


def decision(mode, total, gaps):
    require(mode in ('observe', 'verify') and total.total() > 0, 'no complete collection')
    failed = total.total() - total['PASS'] - total['UNKNOWN']
    measured = 'FAILED' if failed else 'UNPROVEN' if total['UNKNOWN'] else 'PASSED'
    status = 'UNPROVEN' if measured == 'PASSED' and gaps else measured
    return dict(mode=mode, baseline=BASE, samples=total.total(), passed=total['PASS'],
                failed=failed, unknown=total['UNKNOWN'], measured=measured, gaps=gaps,
                gate=status if mode == 'verify' else 'OBSERVATION_ONLY')


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    flags = parser.add_mutually_exclusive_group(required=True)
    for opt in ('verify', 'observe'):
        flags.add_argument('--' + opt, action='store_true')
    parser.add_argument('--cases', action='store_true', help='also print synthetic case IDs by status')
    args = parser.parse_args()
    mode = 'verify' if args.verify else 'observe'
    require(not {'GIT_DIR', 'GIT_WORK_TREE', 'GIT_COMMON_DIR', 'GIT_OBJECT_DIRECTORY',
                 'GIT_ALTERNATE_OBJECT_DIRECTORIES'}.intersection(os.environ),
            'run outside any redirected Git environment')
    os.environ['GIT_NO_REPLACE_OBJECTS'] = '1'
    os.environ['GIT_NO_LAZY_FETCH'] = '1'
    print(mode, 'frozen baseline', BASE, flush=True)
    with tempfile.TemporaryDirectory(prefix='p0-batch-') as scratch:
        frozen_tree(Path(scratch))
        total = collect(Path(scratch), mode, args.cases)
    summary = decision(mode, total, GAPS)
    print(json.dumps(summary))
    return int(args.verify and summary['gate'] != 'PASSED')


if __name__ == '__main__':
    try:
        sys.exit(main())
    except Exception as exc:
        print(json.dumps(dict(gate='INCOMPLETE', error=str(exc))), file=sys.stderr)
        sys.exit(2)
