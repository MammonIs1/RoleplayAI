"""Pure integration counterexamples; no Gradle, archives, user data or stored evidence."""

from collections import Counter
from copy import deepcopy
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import check_p0 as gate
from measure import restore_control


class Integration(unittest.TestCase):
    def setUp(self):
        self.parts = []
        self.layout = {}
        for name in gate.LAYOUT:
            ids = [name + '-allow', name + '-refuse']
            self.layout[name] = gate.signature(ids)
            packet = [name, gate.BASE, 'verify', 'new', [[i, 'PASS'] for i in ids]]
            self.parts.append([name, packet, 0])

    def merge(self, parts):
        return gate.merge(parts, 'verify', 'new', self.layout)

    def test_green_only_with_proof_and_no_gaps(self):
        total = self.merge(self.parts)
        self.assertEqual(total, Counter(PASS=16))
        self.assertEqual(gate.decision('verify', total, {})['gate'], 'PASSED')
        self.assertEqual(gate.decision('verify', total, {130: 'static-only'})['gate'], 'UNPROVEN')
        self.assertEqual(gate.decision('verify', total, gate.GAPS)['gate'], 'UNPROVEN')
        self.assertEqual(gate.decision('observe', total, {})['gate'], 'OBSERVATION_ONLY')

    def test_missing_extra_repeated_misplaced(self):
        p = self.parts
        for broken in ([], p[1:], p + p[:1], p[:-1] + p[:1], list(reversed(p))):
            with self.assertRaises(ValueError):
                self.merge(broken)

    def test_stale_wrong_mode_or_candidate(self):
        for index, wrong in [(0, 'scope'), (1, gate.APP), (1, gate.BASE[:7]),
                             (2, 'observe'), (2, 'self-test'), (3, 'old')]:
            broken = deepcopy(self.parts)
            broken[0][1][index] = wrong
            with self.assertRaises(ValueError):
                self.merge(broken)

    def test_bad_ids_empty_or_fake_status(self):
        a, b = self.parts[0][1][-1]
        for bad in ([], [a], [a, a], [b, a], [a, ['other', 'PASS']], [a, b, b],
                    [a, ['restore-refuse', 'SKIPPED']], [a, ['restore-refuse', True]],
                    [a, ['restore-refuse', 'UNKNOWN']], [a, 'PASS']):
            broken = deepcopy(self.parts)
            broken[0][1][-1] = bad
            with self.assertRaises(ValueError):
                self.merge(broken)

    def test_exit_not_evidence(self):
        for rc in (True, 1, 2, 124, -9):
            broken = deepcopy(self.parts)
            broken[0][2] = rc
            with self.assertRaises(ValueError):
                self.merge(broken)
        self.parts[0][1][-1][1][1] = 'FAIL'
        with self.assertRaises(ValueError):
            self.merge(self.parts)

    def test_unknown_is_not_a_failure_or_a_pass(self):
        self.parts[-1][1][-1][0][1] = 'UNKNOWN'
        self.parts[-1][2] = 1
        total = self.merge(self.parts)
        evidence = gate.decision('verify', total, {})
        self.assertEqual((evidence['gate'], evidence['unknown'], evidence['failed']), ('UNPROVEN', 1, 0))
        for marker in ['CREATED_ONLY', 'STARTED', 'REENTERED', 'FRESH', 'STATE']:
            self.parts[-1][1][-1][1][1] = marker
            evidence = gate.decision('verify', self.merge(self.parts), gate.GAPS)
            self.assertEqual((evidence['gate'], evidence['unknown'], evidence['failed']), ('FAILED', 1, 1))

    def test_observation_zero_cannot_clear_rejection(self):
        for _, packet, _ in self.parts:
            packet[2] = 'observe'
        self.parts[0][1][-1][0][1] = 'FAIL'
        total = gate.merge(self.parts, 'observe', 'new', self.layout)
        self.assertEqual(gate.decision('observe', total, {})['measured'], 'FAILED')
        with self.assertRaises(ValueError):
            self.merge(self.parts)

    def test_restore_positive_and_order(self):
        trace = [['insert', 'parent', 'ok']] * 6 + [['insert', 'character_fields', 'field fault']]
        restore_control('late-abort', dict(trace=trace), 'fault')
        restore_control('unrelated-edit', dict(trace=[]), 'apply-preview-only')
        with self.assertRaises(ValueError):
            restore_control('unrelated-edit', dict(trace=[]), 'explicit-stop')
        with self.assertRaises(ValueError):
            restore_control('cancel', dict(trace=[['update']]), 'cancel')
        for damaged in [trace[:-1], trace[1:], trace[::-1], trace + trace[-1:]]:
            with self.assertRaises(ValueError):
                restore_control('late-abort', dict(trace=damaged), 'fault')


if __name__ == '__main__':
    unittest.main()
