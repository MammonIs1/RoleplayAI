"""Internal worker. One fresh W0 observer per Python process; never reads an old report."""

import contextlib
import importlib
import io
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile


def result(ok):
    return 'PASS' if ok else 'FAIL'


def restore_control(case, row, reason):
    if any(e[0] == 'update' for e in row['trace']):
        raise ValueError('review uncounted restore updates')
    if case == 'unrelated-edit' and reason != 'apply-preview-only':
        raise ValueError('unrelated edit needs positive proof of both changes, not a hold')
    if case == 'late-abort':
        writes = [e for e in row['trace'] if e[0] == 'insert']
        if [e[-1] for e in writes] != ['ok'] * 6 + ['field fault'] or writes[-1][1] != 'character_fields':
            raise ValueError('wrong rollback fault position')


def run(name, root):
    # Import only from the frozen scratch tree. Several suites have modules called oracle.
    fixtures = Path.cwd() / 'docs/research/review07'
    number = {'scope': '03', 'budget': '04', 'search': '08', 'stop': '12'}.get(name, '09')
    sys.path.insert(0, str(fixtures / ('w0-' + number)))
    if name == 'portrait':
        import portrait as p
        photos = p.pictures()
        p.self_test(photos)
        cases = p.vectors()
        rows = p.capture(root, cases, photos)
        # portrait.main uses evidence directly, not a separate evaluate().
        return [(r['id'], result(not p.evidence(i, c, r, photos)))
                for i, (c, r) in enumerate(zip(cases, rows, strict=True))]

    if name in ('scope', 'search'):
        import gate
        suite = gate.scope if name == 'scope' else gate.choices
        suite.self_test()
        cases = suite.vectors()
        cls = 'ScopeGateTest' if name == 'scope' else 'LookupGateTest'
        rows = gate.capture_fixture(root, cases, 'ai.roleplay.ui.chat.' + cls, gate.observer)
        passed = suite.evaluate(cases, rows, False)
    else:
        import check
        suite = importlib.import_module(name if name in ('auto', 'edits') else 'oracle')
        suite.self_test()
        cases = suite.vectors()
        if name in ('budget', 'stop'):
            rows = check.capture(cases, root)
        else:
            rows = check.capture(root, cases, edits=name == 'edits', auto=name == 'auto')
            if name == 'auto':
                rows = [suite.stable(row) for row in rows]
        passed = suite.evaluate(cases, rows)

    # Keep each observer's strict verdict above. Also extract the per-case decisions
    # from this same capture; never infer them from a nonzero process exit.
    decisions = []
    if name == 'budget':
        by_id = {(r['case'], r['protocol']): r for r in rows}
        for c in cases:
            for protocol in suite.PROTOCOLS:
                r = by_id[c['case'], protocol]
                decisions.append((r['case'] + '/' + protocol, suite.judge(c, r)[0]))
    else:
        for c, r in zip(cases, rows, strict=True):
            if name == 'scope':
                e = suite.audit(c, r)
                status = result(not suite.controls(c, e) and not any(a['issues'] for a in e['attempts']))
            elif name == 'search':
                e = suite.normalize(c, r)
                status = result(not suite.issues(c, e) and not e['earlyEnd'])
            elif name == 'stop':
                status = suite.verdict(c, r)
            elif name == 'restore':
                ok, reason = suite.verdict(c, r)
                if ok:
                    restore_control(c['id'], r, reason)
                status = result(ok)
            else:
                status = result(not suite.inspect(c, r))
            decisions.append((r['id'], status))
    if passed is not all(v == 'PASS' for _, v in decisions):
        raise ValueError('strict result disagrees with individual decisions')
    return decisions


def main():
    _, name, mode, batch = sys.argv
    if mode not in ('verify', 'observe'):
        raise ValueError('unknown mode')
    rev = subprocess.check_output(['git', 'rev-parse', '--verify', 'HEAD'], text=True).strip()
    log = io.StringIO()
    # Keep Gradle diagnostics out of the single JSON channel.
    with os.fdopen(os.dup(1), 'w') as channel:
        os.dup2(2, 1)
        with tempfile.TemporaryDirectory(prefix='p0-measure-') as tmp, contextlib.redirect_stdout(log):
            decisions = run(name, Path(tmp))
        if [s for s in log.getvalue().splitlines() if s.startswith('HEAD ')] != ['HEAD ' + rev]:
            raise ValueError('missing or mismatched capture revision')
        print(json.dumps([name, rev, mode, batch, decisions]), file=channel)
    return int(mode == 'verify' and any(v != 'PASS' for _, v in decisions))


if __name__ == '__main__':
    sys.exit(main())
