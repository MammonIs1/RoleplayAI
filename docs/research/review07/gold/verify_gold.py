"""Independent checks and reproducible summaries. Nothing here opens Android preferences."""
from itertools import product
from copy import deepcopy
import json
import math
import sys

NAMES = ['珊瑚红', '琥珀', '青', '黛蓝', '紫', '绿', '粉', '金']
ACCENTS = 'e05d4b de9a3a 2fa98c 5b8def 8f6fe8 4caf7d e86fa8 d4a94a'.split()
BADGES = ('success', 'warning', 'danger', 'info')
SPEAKERS = '甲乙丙丁戊己庚辛壬癸'


def check(ok, key):
    if not ok:
        raise ValueError(key)


def mix(c, bg, alpha):
    a = math.floor(alpha * 255 + .5)
    return bytes(round((v * a + w * (255 - a)) / 255)
                 for v, w in zip(bytes.fromhex(c), bytes.fromhex(bg), strict=True)).hex()


def level(s):
    def channel(v):
        x = v / 255
        return x / 12.92 if x <= .04045 else ((x + .055) / 1.055) ** 2.4
    return sum(w * channel(v) for w, v in zip([.2126, .7152, .0722], bytes.fromhex(s), strict=True)) + .05


def inspect(read, i, forced, night, head):
    dark = night if forced == 'system' else forced == 'dark'
    accent = ACCENTS[i]
    check(read['dark'] is dark and read['ink'] == 'ff' + accent, 'theme')
    header = ['ff21252f' if dark else '00edeef0', '59' + accent, 'none'][head]
    check(read['header'] == header and read['printed'] == ['#F5F5F5', '#E8E3FF', 'none'][head], 'header')
    pairs = read['pairs']
    base, fg, surface, tint, dock, panel, error, ideal = (
        '101218 f2f3f5 171a22 21252f 251f25 2c2126 d8574a ffffff' if dark else
        'f6f6f7 17181c ffffff edeef0 fdf4f2 fceeec b3261e 000000').split()
    wanted = {}

    def add(name, ink, bg=base, wash=None):
        wanted[name] = (ink, bg if wash is None else mix(ink, bg, wash))

    add('send', '17181c', accent)
    add('rim', fg, accent)
    add('stop', 'ffffff', error)
    add('notice', accent, dock)
    add('chosen', accent, panel)
    for key, dest in [('stats', dock), ('unchosen', panel)]:
        add(key, mix(fg, dest, (166 if dark else 154) / 255), dest)
    for k in ['pin', 'tableLink']:
        add(k, accent)
    add('nav26', ideal, mix('1b1b1b', base, 128 / 255) if night else mix('ffffff', base, 230 / 255))
    add('statusPaper', ideal)
    add('statusSurface', ideal, surface)
    for k, c in [('cite', accent), ('missing', error)]:
        add(k, c, wash=.12)
        add(k + 'Hit', c, mix(accent, base, .10), .12)
    colors = ('81c784 ffb74d e57373 64b5f6' if night else '2e7d32 ef6c00 c62828 1565c0').split()
    for key, ink in zip(BADGES, colors, strict=True):
        add(key, ink, wash=.12)
    add('accent', accent, wash=.12)
    add('#D4A94A', ACCENTS[7], wash=.12)
    for name in SPEAKERS:
        add('avatar' + name, ACCENTS[[0, 3, 5, 1, 4, 6, 2, 7][ord(name) % 8]], wash=.16)
    add('prefix', 'f6f6f7')
    add('suffix', fg)
    add('fixed', ACCENTS[7])
    add('line', accent, mix(tint, base, .25))
    check(pairs.keys() == wanted.keys(), 'roles')
    for key, (a, b) in wanted.items():
        x, y, ratio = pairs[key]
        check(('ff' + a, 'ff' + b) == (x, y), (key, (a, b), (x, y)))
        check(abs(max(level(a), level(b)) / min(level(a), level(b)) - ratio) < .00002, key)
    check(len(read['traces']) == 4, 'all chart cases')
    for n in (8, 9):
        charts = read['traces'][(n-8)*2:(n-7)*2]
        for swap, chart in enumerate(charts):
            check(len(chart) == n and len({line[1] for line in chart}) == 8, 'palette size')
            for j, (label, color, values) in enumerate(chart, 1):
                expected = n+1-j if swap and j in (1, n) else j
                check(label == f'渡口{j}' and values == [expected, expected], 'named values')
                check((color == read['ink']) == (j in (1, 9)), 'first and ninth')
        legend = lambda chart: [line[:2] for line in chart]
        traces = lambda chart: sorted(line[1:] for line in chart)
        check(legend(charts[0]) == legend(charts[1]), 'legend changed')
        check((traces(charts[0]) == traces(charts[1])) == (n == 9), 'trace collision')


def verify(records):
    rows = records['rows']
    check(records['names'] == NAMES and records['raw'] == '[color=#F6F6F7]不[/color]开船', 'source')
    check(records['legacy'] == [[n, key, 0] for n in [0, 7] for key in ['dark', 'light', 'system', 'system']], 'legacy')
    samples = {}
    for r, (i, mode, h) in zip(rows, product(range(8), ['system', 'dark', 'light'], range(3)), strict=True):
        check(r['choice'] == r['restored'] == [i, mode, h], 'choice')
        check(r['old'] == r['now'] and len(r['now']) == 2, 'readback')
        a, b, c = ['theme_prefs/accent', 'theme_prefs/mode', 'roleplay_settings/table_style']
        p = r['prefs']
        check(r['writes'] == [a, b, c] and set(p) == {a, b, c} and p[a] == i and p[b] == mode, 'preferences')
        check(json.loads(p[c]) == dict(borders=True, borderTone=0, fontSize=1, headerStyle=h,
                                       hAlign=0, vAlign=0), 'template')
        for system, record in enumerate(r['now']):
            inspect(record, i, mode, bool(system), h)
            if h == 1 and mode != 'system':
                samples[i, int(mode == 'dark'), system] = record
    # Ensure regressions do not silently become evidence for the same statements.
    count = 0
    gold = samples[7, 0, 1]
    for path, value in [(['dark'], True), (['ink'], 'ffde9a3a'), (['header'], 'none'),
                        (['printed'], '#D4A94A'), (['pairs', 'prefix', 0], 'ff17181c'),
                        (['pairs', 'notice', 2], 8.087), (['pairs', 'chosen', 1], 'ffffffff'),
                        (['pairs', 'nav26', 0], 'ffffffff'), (['pairs', 'warning', 0], 'ffef6c00'),
                        (['traces', 0, 7, 1], gold['ink']), (['traces', 2, 8, 1], 'ff26a69a'),
                        (['traces', 3, 0, 2], [1, 1])]:
        changed = deepcopy(gold)
        item = changed
        for k in path[:-1]:
            item = item[k]
        item[path[-1]] = value
        try:
            inspect(changed, 7, 'light', True, 1)
        except ValueError:
            count += 1
        else:
            raise ValueError(('accepted wrong value', path))
    print('choices=72 readouts=288 legacy=8 chart controls 8 distinct / 9 collision rejected=', count)
    for app in (0, 1):
        for system in (0, 1):
            gold = samples[7, app, system]['pairs']
            print('gold app/system', app, system, ' '.join(f'{k}={gold[k][2]:.3f}' for k in
                  ['rim', 'send', 'stop', 'notice', 'stats', 'chosen', 'unchosen', 'pin', 'nav26', 'statusPaper',
                   'cite', 'citeHit', 'missing', 'missingHit', *BADGES, 'tableLink', 'prefix', 'suffix', 'line']))
        print('below reference /8 app', app, {k: sum(samples[i, app, app]['pairs'][k][2] < threshold for i in range(8))
              for k, threshold in [('rim', 3), ('notice', 4.5), ('chosen', 3), ('pin', 3), ('cite', 4.5),
                                   ('tableLink', 4.5), ('line', 3)]})
    return [dict(name=name, color='#' + samples[i, 0, 0]['ink'][2:],
                 marks=[dict(notice=r['pairs']['notice'][2], cite=r['pairs']['cite'][2],
                             warning=r['pairs']['warning'][2], prefix=r['pairs']['prefix'][2],
                             lines=r['traces'][2]) for r in (samples[i, 0, 0], samples[i, 1, 1])])
            for i, name in enumerate(NAMES)]


if __name__ == '__main__':
    with open(sys.argv[1]) as source:
        verify(json.load(source))
