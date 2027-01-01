"""Independent read-only contrast, not an app index, a grant issuer or a Room patch."""
from contextlib import closing
from dataclasses import dataclass
import shutil
import sqlite3

from oracle import require


# All active, non-archived discussions are licensed here. Additional scopes require
# explicit synthetic clearance. A visible message alone does NOT grant access.
TITLES = """
SELECT c.id, '', '', '', c.title, '', 0, '', c.title
FROM conversations c WHERE c.archived=0 AND instr(c.title, :text)>0
"""
MESSAGES = """
SELECT c.id, b.id, m.id, v.id, c.title, b.name, bm.position, m.speakerType, v.content
FROM conversations c
JOIN branches b ON b.conversationId=c.id
JOIN branch_messages bm ON bm.branchId=b.id AND bm.deleted=0
JOIN messages m ON m.id=bm.messageId AND m.conversationId=c.id
JOIN message_versions v ON v.messageId=m.id
WHERE c.archived=0 AND instr(v.content, :text)>0 AND (
    (:scope='正文' AND b.id=c.activeBranchId AND v.id=bm.versionId) OR
    (:scope='其他分支' AND b.id<>c.activeBranchId AND v.id=bm.versionId) OR
    (:scope='其他版本' AND b.id=c.activeBranchId AND v.id<>bm.versionId AND
     NOT EXISTS (SELECT 1 FROM branch_messages x WHERE x.versionId=v.id))
)
"""
PAGE = ' ORDER BY 1, 2, 7 DESC, 3, 4 LIMIT 201 OFFSET :offset'
EXTRA = {'其他分支', '其他版本'}


@dataclass(frozen=True)
class Search:
    text: str
    scope: str
    stamp: int


@dataclass(frozen=True)
class Result:
    state: str
    hits: tuple = ()
    more: bool = False


def readable(scope, row):
    _, _, _, _, title, branch, position, speaker, body = row
    if scope == '标题':
        return f'标题｜{title}'
    role = {'USER': '提问', 'AGENT': '回复'}[speaker]
    where = f'{branch}第 {position} 条'
    if scope == '其他版本':
        where += '的另一版，原属哪一支未知'
    return f'{scope}｜{title} · {where} · {role}\n{body}'


class Reader:
    """One synchronous connection per session. No mutable current-hit pointer."""
    def __init__(self, db):
        self.db = db
        self.active = None
        self.grants = frozenset()

    def change_access(self, scopes):
        self.active = None
        self.grants = frozenset(scopes)

    def stamp(self):
        return self.db.execute('PRAGMA data_version').fetchone()[0]

    def issue(self, text, scope='正文'):
        self.active = None
        if scope not in {'标题', '正文'} | EXTRA or not text.strip():
            raise ValueError('scope or text')
        self.active = Search(text.strip(), scope, self.stamp())
        return self.active

    def read(self, ticket, page=0, after_read=lambda: None):
        if ticket is None or ticket is not self.active:
            return Result('已退出或条件已变')
        if not isinstance(page, int) or page < 0:
            raise ValueError('page')
        if ticket.scope in EXTRA and ticket.scope not in self.grants:
            return Result('该范围未开放')
        sql = TITLES if ticket.scope == '标题' else MESSAGES
        try:
            if ticket.stamp != self.stamp():
                return Result('内容有变，请重查')
            rows = self.db.execute(sql + PAGE, dict(scope=ticket.scope, text=ticket.text, offset=200 * page)).fetchall()
            after_read()  # test hook after materialization, before handing any result to a reader
            if ticket is not self.active:
                return Result('已退出或条件已变')
            if ticket.stamp != self.stamp():
                return Result('内容有变，请重查')
        except sqlite3.Error:
            return Result('没查成')
        if not rows:
            return Result('本范围没有' if not page else '没有下一页')
        return Result('只读', tuple(rows[:200]), len(rows) > 200)


def connect(path):
    db = sqlite3.connect(path.as_uri() + '?mode=ro', uri=True, isolation_level=None)
    db.execute('PRAGMA query_only=ON')
    require(db.execute('PRAGMA query_only').fetchone() == (1,), 'read only')
    return db


def check(root, cases, phrase, body, old, sibling, question, title):
    paths = {c['id']: root / f'trial-{n}.sqlite' for n, c in enumerate(cases)}
    outcomes = {}

    def expect(name, result, state, expected=(), more=False):
        require(name not in outcomes and result.state == state and result.more == more, name)
        require(tuple(r[-1] for r in result.hits) == expected, name)
        outcomes[name] = result
        print(name, state, len(result.hits), '还有' if more else '—')

    base = paths['original:reply']
    pristine = base.read_bytes()
    with closing(connect(base)) as db:
        reader = Reader(db)

        def find(name, text, scope, expected):
            result = reader.read(reader.issue(text, scope))
            expect(name, result, '只读' if expected else '本范围没有', expected)
            for hit in result.hits:
                require(text in hit[-1], 'literal hit')
                print(readable(scope, hit))

        find('title', phrase, '标题', (title,))
        find('current', phrase, '正文', (body,))
        find('ask', '回函原话', '正文', (question,))
        find('no-auto-expand', '走北梯', '正文', ())
        expect('unlicensed', reader.read(reader.issue('走北梯', '其他版本')), '该范围未开放')
        reader.change_access(EXTRA)
        find('older', '走北梯', '其他版本', (old,))
        find('elsewhere', '走南梯', '其他分支', (sibling,))
        find('not-past', '走南梯', '其他版本', ())
        find('same', phrase, '其他版本', (body,))
        require(outcomes['current'].hits[0][:4] != outcomes['same'].hits[0][:4], 'duplicate wording')
        find('missing', '走连桥', '正文', ())
        # Text equality cannot revive the first lookup after A → B → A.
        first = reader.issue(phrase)
        reader.issue('回函原话')
        reader.issue(phrase)
        expect('retyped', reader.read(first), '已退出或条件已变')
        pending = reader.issue(phrase)
        expect('overtake', reader.read(pending, after_read=lambda: reader.issue('回函原话')), '已退出或条件已变')
        expect('latest', reader.read(reader.active), '只读', (question,))
        past = reader.issue('走北梯', '其他版本')
        expect('revoked', reader.read(past, after_read=lambda: reader.change_access(())), '已退出或条件已变')
        q = reader.issue(phrase)
        db.set_authorizer(lambda op, *_: sqlite3.SQLITE_DENY if op == sqlite3.SQLITE_SELECT else sqlite3.SQLITE_OK)
        expect('error', reader.read(q), '没查成')
        db.set_authorizer(None)
        expect('local-retry', reader.read(q), '只读', (body,))
        require(db.total_changes == 0, 'reader changes')
    require(base.read_bytes() == pristine, 'unexpected write')

    for case in cases:
        if 'change' not in case:
            continue
        name = case['id'].split(':')[1]
        copy = root / f'actor-{name}.sqlite'
        shutil.copyfile(base, copy)
        with closing(connect(copy)) as db, closing(sqlite3.connect(copy, isolation_level=None)) as other:
            reader = Reader(db)
            request = reader.issue(phrase)

            def write():
                require(other.execute(*case['change']).rowcount == 1, 'actor')

            expect('hold-' + name, reader.read(request, after_read=write), '内容有变，请重查')
            require(db.total_changes == 0 and other.total_changes == 1, 'single actor')
            fresh = reader.read(reader.issue(phrase))
            if name in ('delete', 'branch'):
                expect('again-' + name, fresh, '本范围没有')
            else:
                expect('again-' + name, fresh, '只读', (body if name == 'version' else body + '此句作废。',))
                require(fresh.hits[0][3] == ('twin' if name == 'version' else 'main'), name)
    for n in (200, 201):
        with closing(connect(paths['contrast:' + str(n)])) as db:
            reader = Reader(db)
            request = reader.issue(phrase)
            first = reader.read(request)
            second = reader.read(request, 1)
            require(first.more == (n == 201) and len(first.hits) == 200, 'boundary')
            all_hits = first.hits + second.hits
            require([r[6] for r in all_hits] == list(range(n, 0, -1)) and all_hits[-1][-1] == body, 'pages')
            expect(f'{n}-next', second, '只读' if n == 201 else '没有下一页', (body,) if n == 201 else ())
    changed = root / 'actor-page.sqlite'
    shutil.copyfile(paths['contrast:201'], changed)
    with closing(connect(changed)) as db, closing(sqlite3.connect(changed, isolation_level=None)) as other:
        reader = Reader(db)
        request = reader.issue(phrase)
        require(reader.read(request).more, 'next available')
        require(other.execute("UPDATE branch_messages SET deleted=1 WHERE position=201").rowcount == 1, 'external')
        expect('page-changed', reader.read(request, 1), '内容有变，请重查')
        rerun = reader.read(reader.issue(phrase))
        require(len(rerun.hits) == 200 and not rerun.more and rerun.hits[-1][-1] == body, 'no silent loss')
    with closing(connect(paths['contrast:gaps'])) as db:
        reader = Reader(db)
        request = reader.issue(phrase)
        expect('sparse', reader.read(request), '只读', (body,))
        reader.active = None
        expect('left', reader.read(request), '已退出或条件已变')
    with closing(connect(paths['original:removed'])) as db:
        reader = Reader(db)
        reader.change_access(EXTRA)
        expect('hidden-parent', reader.read(reader.issue('走北梯', '其他版本')), '本范围没有')
    print('independent read checks', len(outcomes))
