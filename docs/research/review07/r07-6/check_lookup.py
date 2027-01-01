"""Run with python3 -B from a reviewed working tree. Offline, no device."""
from pathlib import Path
import json
import sys
import tempfile

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'w0-09'))
from check import capture_fixture
from oracle import canonical, graph, require


def render(root):
    src = root / 'app/src/main/java/ai/roleplay/ui'
    chat = (src / 'chat/ChatScreen.kt').read_text()
    listing = (src / 'chats/ChatsScreen.kt').read_text()

    def block(s, start, end):
        require(s.count(start) == s.count(end) == 1 and s.index(start) < s.index(end), start)
        return s[s.index(start):s.index(end)]

    def one(s, tag):
        line, = [line for line in s.splitlines() if tag in line]
        return line.strip()

    def inside(tag):
        return one(chat, tag).split('onClick = { ', 1)[1].rsplit(' }) {', 1)[0]

    jump = block(chat, '    fun searchJumpTo(', '    LaunchedEffect(highlightedMsgId)')
    for before, after in [('LaunchedEffect(searchCursor, searchHits)', 'fun hitEffect()'),
                          ('LaunchedEffect(pendingJumpId, messages)', 'fun pageEffect()'),
                          ('return@LaunchedEffect', 'return')]:
        require(jump.count(before) == (2 if before.startswith('return') else 1), before)
        jump = jump.replace(before, after)
    base, _ = (HERE.parent / 'w0-09/probe.kt').read_text().split('// Restore scenario follows.\n')
    imports, rest = (HERE.parent / 'w0-01/current.kt').read_text().split('// DAO overrides for Bridge\n')
    overrides, _ = rest.split('// Session\n')
    imports2, rig = (HERE / 'lookup.kt').read_text().split('// Scenario\n')
    code = base + rig
    bind = 'val data = wire.call("select", query.sql, bindings.parameters())'
    pause = '''
        if ("mv.content LIKE" in query.sql) hold?.let { hold = null; it.pause() }'''
    with (root / 'driver.py').open('x') as out:
        out.write((HERE / 'driver.py').read_text())
    for anchor, value in [
        ('private val root = ', imports + imports2 + '\nprivate val root = '),
        (': RoomDatabase() {', ': AppDatabase() {\n    @Volatile var hold: Hold? = null'),
        ('"store.py"', '"driver.py"'), (bind, bind + pause),
        ('    fun messageDao():', overrides.replace('wire.unsupported("registry")', 'RegistryDao_Impl(this)')
         + '    override fun messageDao():'),
        ('@@root@@', json.dumps(str(root)).replace('$', r'\$')),
        ('@@python@@', json.dumps(sys.executable).replace('$', r'\$')),
        ('@@query@@', block(chat, '    private val _searchHits', '    /** T-LOCK：切换消息锁定')),
        ('@@history@@', block(chat, '    fun loadOlderHistory()', '    private fun loadStatsLine()')),
        ('@@versions@@', block(chat, '    fun loadVersions(', '    fun loadContextPreview()')),
        ('@@titles@@', block(listing, '                    val q = query.trim()', '                    if (visible.isEmpty()')),
        ('@@preview@@', block(one(chat, 'versionsFor?.let'), 'v.content.take(40)',
                              ', style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2')),
        ('@@jump@@', jump), ('@@close@@', inside('highlightedMsgId = null; vm.searchInConversation')),
        ('@@advance@@', inside('searchCursor + 1) % searchHits.size')),
        ('@@count@@', one(chat, 'if (searchHits.isEmpty()) "0/0"').removesuffix(',')),
        ('@@days@@', block(chat, '                val out = mutableListOf<Any>()',
                          '            }\n            LazyColumn(modifier = Modifier.weight(1f), state = listState')),
    ]:
        require(code.count(anchor) == 1, anchor)
        code = code.replace(anchor, value)
    require('@@' not in code and 'vm.switchVersion(msg.messageId, v.id)' in chat, 'review version sheet')
    return code


ASK = '回函原话怎么写的？'
HEAD = '校对回信。沿用剧场原来的两行，楼层与日期另核。会前请按此条检查分发给引导员的纸条，勿与上周混用。\n'
QUOTE = '八点后请走西廊'
BODY = HEAD + '只核了第七稿。八点后请走西廊。'
SIBLING = HEAD + '只核了第八稿。散场请走南梯。'
OLD = HEAD + '先前通知：散场请走北梯。'
LATER = '回函原话'
TITLE = '八点后请走西廊 · 待作废'


def sample(kind='normal'):
    base = graph()
    g = {k: [] for k in ('conversations', 'messages', 'message_versions', 'branches', 'branch_messages')}

    def put(table, **kw):
        g[table].append(dict(base[table][0], **kw))

    for cid, title, archived in [('a', '校对', 0), ('b', TITLE, 0), ('c', '校对 · 走北梯', 1)]:
        put('conversations', id=cid, title=title, activeBranchId=cid, archived=archived, mode='CHAT', characterIdsJson='[]')
        put('branches', id=cid, conversationId=cid)

    def add(p, mid, vid, text, user=False, deleted=False, day=1):
        put('messages', id=mid, speakerId=None, speakerType='USER' if user else 'AGENT')
        put('message_versions', id=vid, messageId=mid, content=text, createdAt=day * 86400000,
            source='USER_INPUT' if user else 'AI_GENERATION')
        put('branch_messages', position=p, messageId=mid, versionId=vid, deleted=int(deleted))

    if kind in ('200', '201', 'gaps', 'page-error'):
        count = {'gaps': 2301, 'page-error': 201}.get(kind) or int(kind)
        for p in range(1, count + 1):
            if kind in ('200', '201'):
                add(p, f'm{p}', f'v{p}', BODY if p == 1 else f'待核第{p}条：{QUOTE}。')
            elif p == 1:
                add(p, 'first', 'oldest', BODY)
            else:
                add(p, f'm{p}', f'v{p}', ASK if p == count else '其余说明', p == count, deleted=p < count)
    elif kind != 'empty':
        add(1, 'q', 'q1', ASK, True)
        add(2, 'r', 'main', BODY, deleted=kind == 'removed', day=2)
        for vid, text in [('past', OLD), ('sibling', SIBLING), ('twin', BODY)]:
            put('message_versions', id=vid, messageId='r', content=text, createdAt=86400000)
        put('branches', id='f', name='复核', isMain=0, parentBranchId='a', forkMessageId='r', forkPosition=2)
        put('branch_messages', branchId='f', position=1, messageId='q', versionId='q1')
        put('branch_messages', branchId='f', position=2, messageId='r', versionId='sibling')
        if kind == 'days':
            add(3, 'z', 'z1', '西廊是指哪一段？', True)
    return canonical(g)


def vectors():
    cases = []

    def add(lane, name, q=QUOTE, kind='normal', action='', change=None):
        case = dict(lane=lane, id=f'{lane}:{name}', q=q, initial=sample(kind), maneuver=action, later=LATER)
        if change:
            case['change'] = change
        cases.append(case)

    for lane in ('original', 'contrast'):
        add(lane, 'reply')
        add(lane, 'ask', LATER)
        add(lane, 'heading', '校对')
        add(lane, 'older', '走北梯')
        add(lane, 'elsewhere', '走南梯')
        add(lane, 'absent', '走连桥')
        add(lane, 'empty', kind='empty')
        add(lane, 'removed', kind='removed')
    lane = 'contrast'
    add(lane, 'days', kind='days')
    add(lane, 'close', action='close')
    add(lane, 'overtake', action='overtake')
    add(lane, 'branch', change=("UPDATE conversations SET activeBranchId=? WHERE id='a'", ['f']))
    add(lane, 'delete', change=("UPDATE branch_messages SET deleted=? WHERE branchId='a' AND position=2", [1]))
    add(lane, 'version', change=("UPDATE branch_messages SET versionId=? WHERE branchId='a' AND position=2", ['twin']))
    add(lane, 'extend', change=("UPDATE message_versions SET content=? WHERE id='main'", [BODY + '此句作废。']))
    for n in ('200', '201'):
        add(lane, n, kind=n, action='cycle')
    for name in ('gaps', 'page-error'):
        add(lane, name, kind=name, action=name)
    return cases


def observe(root):
    cases = vectors()
    rows = capture_fixture(root, cases, 'ai.roleplay.ui.data.FindTextTest', render)
    return cases, rows


def assess(cases, rows):
    # Descriptive checks for this baseline, not requirements to keep the defects.
    errors, zeros, altered = 0, 0, 0
    views = {}
    for c, row in zip(cases, rows, strict=True):
        name = c['id']
        original = c['lane'] == 'original'
        suffix = name.split(':')[1]
        require(name == row['id'] and c['initial'] == row['initial'], name)
        require(row['change'] == int('change' in c) and row['final'] == row.get('external', c['initial']), name)
        require(row['pageFaults'] == int(suffix == 'page-error'), name)
        events = row['search']
        require(len(events) == (2 if suffix in ('gaps', 'overtake') else 1), name)
        for i, e in enumerate(events):
            require(e['bound'] == ['a', c['later'] if i else c['q'], 200], name)
            require(r"ESCAPE '\\'" in e['original'] and e['original'].count('bm.deleted = 0') == 1, name)
            require(e['executed'] == (e['original'] if original else
                                      e['original'].replace(r"ESCAPE '\\'", r"ESCAPE '\'")), name)
            require(('error' in e) == (original and suffix != 'empty'), name)
            require(('error' in e) != ('positions' in e), name)
            if suffix == 'empty':
                require(e.get('positions') == [], name)
            if original:
                errors += int('error' in e)
                zeros += int(e.get('positions') == [])
            else:
                altered += 1

        view = row['readback']
        require(view['titles'] == ([TITLE] if c['q'] == QUOTE else ['校对'] if c['q'] == '校对' else []), name)
        require(view['archived'] == (['校对 · 走北梯'] if c['q'] in ('走北梯', '校对') else []), name)
        frames = {f['stage']: f for f in view['frames']}
        require(len(frames) == len(view['frames']), name)
        for f in frames.values():
            if 'highlight' in f:
                require(f['at'] == f['highlight'], name + ' day offset')
        p = frames['after']
        if original:
            require(p['counter'] == '0/0' and not any(k in p for k in ('hit', 'error', 'scroll', 'pending')), name)
        else:
            views[suffix] = frames
            if suffix in ('older', 'elsewhere', 'empty', 'removed', 'absent'):
                require(events[0]['positions'] == [] and p['counter'] == '0/0', name)
            elif suffix in ('200', '201'):
                n = int(suffix)
                require(events[0]['positions'] == list(range(n, n-200, -1)) and view['distinct'] == 200, name)
                require(p['counter'] == frames['wrapped']['counter'] == '1/200', name)
            else:
                require(c['q'] in p['hit'] and p['counter'] == '1/1', name)
        print(name, c['q'], ['SQL-error' if 'error' in e else len(e['positions']) for e in events],
              [(k, f['counter'] if f['open'] else 'closed', f.get('highlight'), f.get('pending'), f['floor'])
               for k, f in frames.items() if k != 'published'])
        if name == 'original:reply':
            older = [v for v in view['previews'] if not v[1]]
            require(len(older) == 3 and len({tuple(v[2:5]) for v in older}) == 1, 'same preview')
            require({v[5] for v in older} == {BODY, OLD, SIBLING} and older[0][4] == HEAD[:40], 'distinct bodies')
            print('标题', view['titles'], '非当前版预览', older[0][2:5], '实际末行', sorted(v[5].splitlines()[-1] for v in older))

    def after(key):
        return views[key]['after']
    require(after('reply')['body'] == BODY and after('ask')['body'] == ASK and after('heading')['body'] == BODY, 'fresh')
    require(after('days')['duplicates'] == 1 and after('days')['scroll'] == after('reply')['scroll'] == 3, 'dates')
    require(not after('close')['open'] and after('close')['body'] == BODY, 'closed')
    require(views['overtake']['held']['body'] == ASK and after('overtake')['text'] == LATER and
            after('overtake')['body'] == BODY and LATER not in BODY, 'order')
    require(after('branch')['branch'] == 'f' and after('branch')['body'] == SIBLING, 'branch')
    require(after('version')['highlight'] == 'r@2:twin' and after('version')['body'] == BODY, 'same text')
    require(after('extend')['body'] == BODY + '此句作废。' and '作废' not in after('extend')['hit'], 'same ID')
    require(after('delete')['pending'] == 'r' and 'scroll' not in after('delete'), 'deleted')
    gaps = views['gaps']
    require(gaps['published']['floor'] == 2101 and gaps['after']['floor'] == 101 and gaps['after']['size'] == 1 and
            gaps['new']['body'] == ASK and gaps['closed']['pending'] == 'first' and gaps['closed']['counter'] == '0/0'
            and not gaps['manual']['open'] and gaps['manual']['body'] == BODY and gaps['manual']['size'] == 2, 'gaps')
    require(after('page-error')['error'] == '加载更早的消息失败，请重试' and after('page-error')['pending'] == 'first', 'older error')
    require((len(rows), errors, zeros, altered) == (27, 7, 1, 21), 'review query matrix')
    print('cases', len(rows), 'original errors/zeros', errors, zeros, 'contrast queries', altered)


if __name__ == '__main__':
    from reader import check
    with tempfile.TemporaryDirectory(prefix='lookup-') as tmp:
        data, records = observe(Path(tmp))
        assess(data, records)
        check(Path(tmp), data, QUOTE, BODY, OLD, SIBLING, ASK, TITLE)
