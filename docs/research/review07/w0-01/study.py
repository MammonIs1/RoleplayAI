"""Offline W0-01 study; run from a trusted reviewed HEAD. No Android device."""

import argparse
from contextlib import closing
import json
from pathlib import Path
import re
import sqlite3
import subprocess
import sys
import tempfile

import draft

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'w0-09'))
from check import capture_fixture
from oracle import canonical, graph, require


def render(root):
    ui = root / 'app/src/main/java/ai/roleplay/ui'
    chat = (ui / 'chat/ChatScreen.kt').read_text()
    listing = (ui / 'chats/ChatsScreen.kt').read_text()

    def block(src, start, end):
        require(src.count(start) == src.count(end) == 1 and src.index(start) < src.index(end), start)
        return src[src.index(start):src.index(end)]

    methods = block(chat, '    fun buildExportText(', '    fun regenerateMessage(')
    methods += block(listing, '    fun buildConversationMarkdown(', '    fun setArchived(')
    start = 'private fun convTitle('
    require(listing.count(start) == 1 and listing[listing.index(start):].count('}') == 1, start)
    methods += listing[listing.index(start):]
    main, _ = (HERE.parent / 'w0-09/probe.kt').read_text().split('// Restore scenario follows.\n')
    imports, rest = (HERE / 'current.kt').read_text().split('// DAO overrides for Bridge\n')
    overrides, scenario = rest.split('// Session\n')
    code = main + scenario
    for anchor, value in [('private val root = ', imports + '\nprivate val root = '),
                          (': RoomDatabase() {', ': AppDatabase() {'),
                          ('    fun messageDao():', overrides + '    override fun messageDao():'),
                          ('@@export@@', methods), ('@@root@@', json.dumps(str(root)).replace('$', r'\$')),
                          ('@@python@@', json.dumps(sys.executable).replace('$', r'\$'))]:
        require(code.count(anchor) == 1, anchor)
        code = code.replace(anchor, value)
    return code


QUESTION = '给我整理一下场馆通知。'
TITLE = '三号场馆'
PARA = '北厅今晚八点入场，西门验票。'
MINE = '北厅今晚八点入场，东门验票。'
BODY = f'组内核对。\n\n{PARA}\n\n名单另发。'
EDIT = BODY.replace(PARA, MINE)
LONG = BODY + '附页待补。'


def source(ai_control=False):
    g = graph()
    del g['characters'], g['character_fields']
    g['conversations'][0].update(mode='CHAT', characterIdsJson='[]', title=TITLE)
    msg = g['messages'][0]
    msg.update(speakerType='AGENT', speakerId=None)
    g['messages'].append(dict(msg, id='q', speakerType='USER'))
    v = g['message_versions'][0]
    v.update(id='v1', content=BODY)
    g['message_versions'].extend([dict(v, messageId='q', id='u', source='USER_INPUT', content=QUESTION),
                                  dict(v, id='v2', createdAt=3)])
    if ai_control:
        g['message_versions'].append(dict(v, id='v3', content=EDIT, createdAt=4000))
    row = g['branch_messages'][0]
    row.update(position=2, versionId='v1')
    g['branch_messages'].append(dict(row, messageId='q', versionId='u', position=1))
    return canonical(g)


def vectors():
    cases = []

    def case(name, *steps, save=EDIT):
        cases.append(dict(id=name, action=list(steps), save=save, extended=LONG, initial=source(name == 'other'),
                          late=False, competing=[], fault=None))

    case('still')
    case('same', 'same')
    case('other', 'other')
    case('extend', 'extend')
    case('edit', 'edit')
    case('late-same', 'same', 'edit')
    case('late-extend', 'extend', 'edit')
    case('fork-edit', 'fork', 'edit')
    case('fork-only-para', 'fork', 'edit', save=MINE)
    case('back', 'fork', 'edit', 'return')
    case('pick-from-main', 'fork', 'edit', 'return', 'edited')
    return cases


def stable(view):
    # Omit only the list export's runtime clock, never the message times.
    line, count = re.subn(r'(?m)^(> 导出自 RoleplayAI · )[^\n·]+( · 共 )', r'\1TIME\2', view['list'])
    require(count == 1, 'list stamp')
    return dict(view, list=line)


def assess(cases, rows, events):
    views = {}
    for case, row in zip(cases, rows, strict=True):
        name = case['id']
        require(name == row['id'] and row['initial'] == row['base'] == case['initial'], name)
        seen, got = [stable(row['readback'][k]) for k in ('before', 'after')]
        require(seen['active'] == 'a' and seen['a'][:4] == ['v1', None, 'AI_GENERATION', BODY], name)
        result = row['final']
        versions = {r['id']: r for r in result['message_versions']}
        for orig in case['initial']['message_versions']:
            expect = dict(orig, content=LONG) if orig['id'] == 'v1' and 'extend' in case['action'] else orig
            require(versions[orig['id']] == expect, name)
        require(result['messages'] == case['initial']['messages'], name)
        if name == 'still':
            require(result == case['initial'], name)
        if 'edit' in case['action']:
            require(versions['e']['source'] == 'USER_EDIT' and versions['e']['content'] == case['save'], name)
        for r in result['branch_messages']:
            if r['messageId'] != 'a':
                continue
            v = versions[r['versionId']]
            require(got[r['branchId']] == [v['id'], v['parentVersionId'], v['source'], v['content'],
                                           sum(i['messageId'] == 'a' for i in versions.values())], name)
        require(got['active'] == result['conversations'][0]['activeBranchId'], name)
        views[name] = got
        if events:
            print(json.dumps(dict(id=name, before=seen, after=got), sort_keys=True, ensure_ascii=False))
        print(name, 'active', got['active'], 'main', got['a'][:3], 'fork', got.get('fork', [])[:3],
              'same-output', [seen[k] == got[k] for k in ('chat', 'list')])

    for k in ('chat', 'list'):
        print(k, 'AI vs user edit same:', views['other'][k] == views['edit'][k],
              'incl. title/question in paragraph branch:',
              all(s in views['fork-only-para'][k] for s in (TITLE, QUESTION, MINE)))
    # Descriptive contrast, not a requirement to keep a defect after a fix.
    print('current observations:', len(views), 'no production draft exercised')


def capture(root, events=False):
    cases = vectors()
    rows = capture_fixture(root, cases, 'ai.roleplay.ui.data.ParagraphTest', render)
    assess(cases, rows, events)
    return rows


# This grant is an experimental premise. v14 does not supply it. Exactly one
# synthetic issuer, with fixed IDs and an immutable mapping to paragraph two.
ISSUE = """
CREATE TABLE grant_one (
    ticket TEXT PRIMARY KEY, conv TEXT, branch TEXT, msg TEXT, ver TEXT, para INTEGER,
    edition INTEGER, decision INTEGER, sealed INTEGER, readable INTEGER,
    keep_local INTEGER, linkable INTEGER
);
INSERT INTO grant_one VALUES('mark','a','a','a','v1',2,1,1,1,1,1,1);
CREATE TRIGGER edition AFTER UPDATE ON message_versions WHEN old.id='v1'
BEGIN UPDATE grant_one SET edition=edition+1, sealed=0; END;
CREATE TRIGGER decision AFTER UPDATE OF readable,keep_local,linkable ON grant_one
BEGIN UPDATE grant_one SET decision=decision+1; END;
"""


def change(db, sql, args=()):
    require(db.execute(sql, args).rowcount == 1, sql)


def scratch(path):
    db = sqlite3.connect(path, timeout=0, isolation_level=None)
    db.execute('PRAGMA foreign_keys=ON')
    return closing(db)


def trial(original, folder, case):
    folder.mkdir()
    book = folder / 'work.sqlite'
    copy = folder / 'issuer.sqlite'
    with scratch(copy) as issuer, scratch(book) as db:
        original.backup(issuer)
        issuer.executescript(ISSUE)
        db.executescript(draft.SCHEMA)
        db.execute('ATTACH DATABASE ? AS src', (str(copy),))
        if case == 'writing':
            change(issuer, 'UPDATE grant_one SET sealed=0')
        if case == 'without-link':
            change(issuer, 'UPDATE grant_one SET linkable=0')
        seen = draft.preview(db)
        if case == 'writing':
            require(seen is None, case)
        else:
            allowed_link = case != 'without-link'
            require(seen == draft.Preview('mark', 1, 1 if allowed_link else 2, 'v1', PARA, allowed_link), case)
        if case == 'same':
            change(issuer, "UPDATE branch_messages SET versionId='v2' WHERE messageId='a'")
        elif case in ('extend', 'extend-back'):
            change(issuer, "UPDATE message_versions SET content=? WHERE id='v1'", (LONG,))
            if case == 'extend-back':
                change(issuer, "UPDATE message_versions SET content=? WHERE id='v1'", (BODY,))
            change(issuer, 'UPDATE grant_one SET sealed=1')
            new = draft.preview(db)
            require(new.text == seen.text and new.version == seen.version and new.edition > seen.edition, case)
        elif case in ('read-lost', 'reissued'):
            change(issuer, 'UPDATE grant_one SET readable=0')
            if case == 'reissued':
                change(issuer, 'UPDATE grant_one SET readable=1')
                require(draft.preview(db).decision != seen.decision, case)
        elif case == 'keep-lost':
            change(issuer, 'UPDATE grant_one SET keep_local=0')
        elif case == 'link-abort':
            db.execute("""CREATE TRIGGER cut BEFORE INSERT ON link
                       BEGIN SELECT RAISE(ABORT,'link interrupted'); END""")
        busy = []

        def revoke():
            try:
                change(issuer, 'UPDATE grant_one SET readable=0')
            except sqlite3.OperationalError as e:
                require(e.sqlite_errorcode == sqlite3.SQLITE_BUSY, e)
                busy.append(True)

        before = tuple(issuer.iterdump())
        try:
            status = draft.adopt(db, seen, revoke if case == 'racing' else None)
        except sqlite3.IntegrityError as e:
            require(case == 'link-abort' and str(e) == 'link interrupted', case)
            status = 'rollback'
        require(before == tuple(issuer.iterdump()) and not db.in_transaction, case)
        require(busy == ([True] if case == 'racing' else []), case)
        if case in ('racing', 'detached', 'without-link', 'post-switch', 'post-extend'):
            require(status == 'saved', case)
            if case == 'racing':
                change(issuer, 'UPDATE grant_one SET readable=0')
            if case == 'post-switch':
                change(issuer, "UPDATE message_versions SET content=? WHERE id='v2'", (EDIT,))
                change(issuer, "UPDATE branch_messages SET versionId='v2' WHERE messageId='a'")
            if case == 'post-extend':
                change(issuer, "UPDATE message_versions SET content=? WHERE id='v1'", (LONG,))
                change(issuer, 'UPDATE grant_one SET sealed=1')
            back = draft.look_back(db)
            require(back == (PARA if case in ('detached', 'post-switch') else None), case)
        else:
            require(status == ('rollback' if case == 'link-abort' else 'review'), case)

    # Check committed rows through an independent connection, not a successful return code.
    with scratch(book) as reopened:
        saved = status == 'saved'
        expected = [(1, 1, PARA, 0, 'copy', 0)] if saved else []
        link = [(1, 'mark', 1)] if saved and case != 'without-link' else []
        require(reopened.execute('SELECT * FROM work').fetchall() == expected, case)
        require(reopened.execute('SELECT * FROM link').fetchall() == link, case)
        require(reopened.execute('PRAGMA integrity_check').fetchone() == ('ok',), case)
    print('proposal', case, status, 'work', len(expected), 'link', len(link))
    return before


def cold(folder, op, **kwargs):
    result = subprocess.run([sys.executable, '-I', str(HERE / 'draft.py')], cwd=folder,
                            input=json.dumps(dict(op=op, **kwargs)), text=True,
                            stdout=subprocess.PIPE, timeout=10, check=True)
    return json.loads(result.stdout)


def offline(folder, expected):
    # The cold editor gets only work.sqlite. Its script has no source fixture or expected sentences.
    issuer = folder / 'issuer.sqlite'
    disconnected = folder.parent / 'disconnected.sqlite'
    issuer.rename(disconnected)
    require(list(folder.iterdir()) == [folder / 'work.sqlite'], 'work only')
    offset = PARA.index('西')
    require(cold(folder, 'source') is None, 'missing source must not resolve')
    require(cold(folder, 'read') == [1, PARA, 0, 'copy'], 'independent copy')
    require(cold(folder, 'write', revision=1, offset=offset, char='东') == 'saved', 'one edit')
    require(cold(folder, 'write', revision=1, offset=offset, char='南') == 'stale', 'late editor')
    after = [2, MINE, offset + 1, 'rewrite']
    require(cold(folder, 'read') == after, 'cold read')

    def check(op, target, want, revision=2):
        actual = cold(folder, op, target=target, revision=revision)
        require(actual == want, (op, target, want, actual))
        print('cold', op, target, actual)

    check('offer', 'first', 'blocked')
    require(not (folder / 'first.txt').exists(), 'no destination write')
    with scratch(folder / 'work.sqlite') as db:
        # Separate explicit local permission for revision 2, not inferred from reading the source.
        change(db, 'UPDATE work SET exportable=1 WHERE id=1 AND revision=2')
    check('offer', 'first', 'blocked', revision=1)
    with (folder / 'first.txt').open('xb') as f:
        f.write(b'existing')
    check('offer', 'first', 'unavailable')
    require((folder / 'first.txt').read_bytes() == b'existing', 'no overwrite')
    check('offer', 'second', 'unverified')
    second = folder / 'second.txt'
    require(second.read_bytes() == MINE.encode(), 'bytes before receiver change')
    # Inject recipient substitution of the same length, then a short readback.
    second.write_bytes(PARA.encode())
    check('readback', 'second', 'different')
    second.write_bytes(MINE.encode()[:-1])
    check('readback', 'second', 'different')
    require(cold(folder, 'read') == after, 'failure changed draft')
    check('offer', 'third', 'unverified')
    check('readback', 'third', 'equal')
    exported = (folder / 'third.txt').read_bytes()
    require(exported == MINE.encode('utf-8') and exported.decode('utf-8') == MINE, 'only edited text')
    require(not issuer.exists() and cold(folder, 'read') == after, 'detached')
    with scratch(folder / 'work.sqlite') as db:
        db.execute('ATTACH DATABASE ? AS src', (str(disconnected),))
        require(draft.look_back(db) == PARA and list(draft.offline(db, 'read')) == after, 'source vs rewrite')
    with scratch(disconnected) as sql:
        require(tuple(sql.iterdump()) == expected, 'original altered')
    print('cold: one edit, cursor', after[2], 'UTF-8 bytes', len(exported), 'issuer unchanged')


def experiment(seed, root):
    require(seed.is_file(), 'missing still control')
    with closing(sqlite3.connect(seed.as_uri() + '?mode=ro', uri=True)) as original:
        require(original.execute('SELECT id,content FROM message_versions ORDER BY id').fetchall() ==
                [('u', QUESTION), ('v1', BODY), ('v2', BODY)], 'not the synthetic control')
        for name in ('writing', 'same', 'extend', 'extend-back', 'read-lost', 'reissued', 'keep-lost',
                     'link-abort', 'without-link', 'post-switch', 'post-extend', 'racing', 'detached'):
            expected = trial(original, root / name, name)
            if name == 'detached':
                detached = expected
    offline(root / 'detached', detached)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--events', action='store_true')
    parser.add_argument('--current-only', action='store_true')
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix='w0-01-') as tmp:
        root = Path(tmp)
        capture(root, args.events)
        if not args.current_only:
            experiment(root / 'trial-0.sqlite', root)


if __name__ == '__main__':
    main()
