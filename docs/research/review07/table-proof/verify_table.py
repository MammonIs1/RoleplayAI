"""Independent assertions for the synthetic corpus. Refuse every known-bad measurement."""
import copy
import json
from pathlib import Path
import sys


def need(ok, what):
    if not ok:
        raise ValueError(what)


def visible(sheet):
    return [[c['text'] for c in row] for row in sheet['chat']['cells']]


def inspect(log):
    cases = log['cases']
    required = '''base otherTarget outside opposite inside plain literal strike joined separate uneven short
                  long folded wide area justify units unitsBold gone encoded committed failure'''.split()
    need(sorted(cases) == sorted(required), 'case inventory')
    need('SC' in log['font'], 'CJK face')
    need(log['outsidePixels'] == log['oppositePixels'] == 0 and log['targetPixels'] > 0, 'pixel controls')
    saved = drawn = decoded = 0
    for key, s in cases.items():
        a, b = s['chat'], s['canvas']
        def body(t):
            return {k: v for k, v in t.items() if k != 'seed'}
        need(body(a) == body(b), key + ' routes')
        need((a['seed'], b['seed']) == ('chat:m:7:T2', 'canvas:c:m:7:T2'), key + ' seeds')
        nl = '\r\n'
        raw = s['source'].removeprefix('表前一行' + nl*2).removesuffix(nl*2 + '表后一行')
        if key == 'separate':
            raw = raw.split(nl*2)[0]
        need(a['pending'] == s['source'] and a['raw'] == raw, key + ' source boundaries')
        need(a['fold'] == (key in ('area', 'folded')), key + ' fold')
        result = {'wide': 'limited', 'area': 'limit', 'gone': 'cancelled', 'encoded': 'cancelled',
                  'committed': 'cancelled', 'failure': 'failed'}.get(key, 'saved')
        need(s['result'] == result, key + ' result')
        if key == 'wide':
            need('limited' in a and 'grid' not in a and 'draws' not in s, key)
            continue
        rows = raw.split(nl)
        expected = []
        for line in rows[:1] + rows[2:]:
            # These fixtures use only one escape, never arbitrary Markdown.
            cols = [c.strip().replace('\u0001', '|') for c in
                    line.strip('|').replace('\\|', '\u0001').split('|')]
            expected.append((cols + [''] * 5)[:5])
        need(a['grid'] == expected, key + ' admitted grid')
        need(len(a['cells']) == len(expected) and all(len(r) == 5 for r in a['cells']), key + ' cells')
        need(s.get('busy', False) == (key in ('encoded', 'committed')), key + ' exclusion')
        need(s['commit'] == (result == 'saved' or key == 'committed'), key + ' commit')
        need(s['discard'] == (key in ('failure', 'encoded')), key + ' discard')
        need(s['allocated'] == s['released'] == (key not in ('area', 'gone')), key + ' release')
        need(('draws' in s) == (s['allocated'] == 1), key + ' draws')
        need(s.get('roundtrip', False) == bool(s['commit']), key + ' decoded')
        if s['commit']:
            w, h = s['size']; decoded += 1
            need(0 < max(w, h) <= 8192 and 0 < w*h <= 4194304, key + ' dimensions')
        if 'draws' in s:
            runs = s['draws']; drawn += len(runs)
            ink = ''.join(r[0] for r in runs)
            need(ink == ''.join(''.join(row) for row in expected), key + ' complete drawing order')
            need(all(x >= 0 and y >= 0 and rgb == -14606047 for _, x, y, _, _, rgb in runs), key + ' ink')
            need(all(r[4] == (i < 5) for i, r in enumerate(runs)), key + ' header only bold')
        if result == 'saved':
            saved += 1
    base = cases['base']; a = base['chat']
    need(visible(base) == [['渡口', '时刻', '安排', '潮高', '依据'],
                           ['北渡', '09:30', '不开船', '2.5米', '公告'],
                           ['南渡', '11:30', '停航待定', '2.6 m', 'A|B']], 'reading text')
    north, south = a['cells'][1:]
    need(north[2]['runs'][0][:3] == [0, 1, 0xfff6f6f7 - 2**32], 'negation color')
    need(north[3]['runs'][1][3] and north[4]['runs'][0][4] and south[2]['runs'][0][5]
         and south[3]['runs'][0][6], 'styles')
    for name in ('outside', 'opposite', 'otherTarget', 'uneven', 'separate'):
        need(cases[name]['chat']['cells'] == a['cells'], name + ' reading')
        need((cases[name]['draws'] == base['draws']) == (name != 'otherTarget'), name + ' ink')
    need(cases['outside']['chat']['raw'] != cases['opposite']['chat']['raw'], 'correction')
    need('更正：开船' in visible(cases['inside'])[1][2], 'inside correction')
    need(visible(cases['joined'])[-1] == ['另记', '退票', '', '', ''], 'joined row')
    need(visible(cases['short'])[-1][-1] == '', 'padded row')
    need(visible(cases['plain'])[1] == visible(base)[1], 'style control')
    for name in ('strike', 'literal'):
        cell = cases[name]['chat']['cells'][1][2]
        need(cell['text'] == '不开船' and cell['runs'][0][4:] == [True, False, False], name + ' inner link')
    need(cases['units']['chat']['align'][3] == 'Right' and cases['unitsBold']['chat']['align'][3] == 'Start'
         and visible(cases['units']) == visible(cases['unitsBold']), 'numeric alignment')
    need(visible(cases['long'])[1][2].endswith('不开船'), 'long cell')
    lines = sum('最' in r[0] or '看' in r[0] or '不开船' in r[0] for r in cases['long']['draws'])
    need(lines > 6, 'long cell draws')
    return [len(cases), drawn, saved, decoded, lines]


def verify(log):
    stats = inspect(log)
    changes = [('targetPixels', 0), ('outsidePixels', 1), ('oppositePixels', 1),
               ('base.chat.cells.1.2.text', '开船'), ('base.canvas.cells.1.3.text', '2.5'),
               ('base.draws.6.0', '10:30'), ('otherTarget.draws.9.0', '公告'),
               ('outside.chat.raw', ''), ('wide.result', 'saved'), ('area.allocated', 1),
               ('encoded.commit', 1), ('committed.discard', 1), ('failure.released', 0), ('gone.result', 'saved')]
    for path, value in changes:
        trial = copy.deepcopy(log)
        obj = trial if '.' not in path else trial['cases']
        route = [int(k) if k.isnumeric() else k for k in path.split('.')]
        for step in route[:-1]:
            obj = obj[step]
        need(obj[route[-1]] != value, path + ' mutation ineffective')
        obj[route[-1]] = value
        try:
            inspect(trial)
        except ValueError:
            continue
        raise ValueError('mutation accepted: ' + path)
    print('cases,draws,saved,decoded,long markers', stats, 'rejected', len(changes))
    c = log['cases']
    print('font', log['font'], 'target pixels', log['targetPixels'], 'size', c['base']['size'])
    print('base and justified:', [r[0] for r in c['base']['draws']], [r[0] for r in c['justify']['draws']])
    # Pass only the approved reading cells and the separate discrepancy, not raw targets or full messages.
    return {'rows': visible(c['outside']), 'note': c['outside']['chat']['raw'].split('\r\n')[2].split('|')[-2].strip(),
            'strike': c['base']['chat']['cells'][2][2]['runs'][0][:2]}


if __name__ == '__main__':
    verify(json.loads(Path(sys.argv[1]).read_text()))
