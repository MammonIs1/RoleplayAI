"""Proposal, not application code. One source, one local draft, one fixed reviewer, one use."""

from contextlib import closing
import sqlite3

import draft
from oracle import require
from store import Session
from study import ISSUE, MINE, PARA, source


SCHEMA = '''
CREATE TABLE permit (id INTEGER PRIMARY KEY, revision INTEGER, reviewer TEXT,
    destination TEXT, purpose TEXT, generation INTEGER, enabled INTEGER);
CREATE TABLE ticket (attempt INTEGER PRIMARY KEY, revision INTEGER, reviewer TEXT,
    destination TEXT, purpose TEXT, generation INTEGER, reply TEXT, adopted_at_revision INTEGER,
    empty INTEGER NOT NULL DEFAULT 0);
CREATE VIEW permitted AS SELECT t.* FROM ticket t JOIN permit p ON p.id=1 AND p.enabled=1 AND
    p.generation=t.generation AND p.revision=t.revision AND p.reviewer=t.reviewer AND
    p.destination=t.destination AND p.purpose=t.purpose;
'''


def open_work(path):
    return closing(sqlite3.connect(path.as_uri() + '?mode=rw', uri=True, timeout=0))


def dispatch(path, preview):
    # Mark first, not after the return. A missing answer is deliberately ambiguous.
    with open_work(path) as db, db:
        db.execute('BEGIN IMMEDIATE')
        eligible = db.execute('''SELECT p.revision, reviewer, destination, purpose, generation, w.text
            FROM permit p JOIN work w ON p.revision=w.revision WHERE enabled=1 AND w.id=1 AND p.id=1''').fetchone()
        if eligible != preview or eligible is None:
            return None
        result = db.execute('''INSERT INTO ticket(attempt,revision,reviewer,destination,purpose,generation)
            VALUES(1,?,?,?,?,?) ON CONFLICT(attempt) DO NOTHING''', eligible[:-1])
        if result.rowcount == 1:
            return eligible[1], eligible[2], eligible[3], eligible[-1]


def receive(path, attempt, reply):
    # One trusted local callback capability in this fixture. A model never picks an attempt number.
    with open_work(path) as db, db:
        blank = not reply.strip()
        result = db.execute('''UPDATE ticket SET reply=?,empty=? WHERE attempt=? AND reply IS NULL AND empty=0
            AND attempt IN (SELECT attempt FROM permitted)''', (None if blank else reply, blank, attempt))
        return result.rowcount == 1


def inspect(path):
    with open_work(path) as db:
        db.execute('PRAGMA query_only=ON')
        row = db.execute('''SELECT w.revision,w.text,w.exportable,t.revision,p.reply,p.adopted_at_revision,
                p.attempt,p.empty FROM work w LEFT JOIN ticket t ON t.attempt=1
                LEFT JOIN permitted p ON p.attempt=t.attempt WHERE w.id=1''').fetchone()
        revision, text, export, target, reply, used, allowed, blank = row
        status = ('none' if target is None else 'unavailable' if not allowed else 'empty' if blank else
                  'unknown' if reply is None else 'adopted' if used else 'older' if target != revision else 'unapplied')
        return status, revision, text, export, target, reply, used


def append_by_person(path, seen, *, abort=False):
    # Explicit “append this sentence”; opening a reply and receiving it never call this.
    status, revision, body, _, target, reply, _ = seen
    if status != 'unapplied' or revision != target:
        return False
    with open_work(path) as db, db:
        db.execute('BEGIN IMMEDIATE')
        if not db.execute('''SELECT 1 FROM permitted WHERE attempt=1 AND revision=?
                AND reply=? AND adopted_at_revision IS NULL''', (target, reply)).fetchone():
            return False
        new = body + '\n' + reply
        changed = db.execute('''UPDATE work SET revision=revision+1, text=?, cursor=?, kind='rewrite', exportable=0
            WHERE id=1 AND revision=? AND text=?''', (new, len(new), target, body))
        if changed.rowcount != 1:
            return False
        if abort:
            db.execute("""CREATE TEMP TRIGGER fail_stamp BEFORE UPDATE ON ticket
                BEGIN SELECT RAISE(ABORT,'stamp fault'); END""")
        require(db.execute('UPDATE ticket SET adopted_at_revision=? WHERE attempt=1', (target+1,)).rowcount == 1,
                'missing adoption')
        return True


def edit(path, revision, char):
    with open_work(path) as db:
        require(draft.offline(db, 'write', revision, MINE.index('东'), char) == 'saved', 'edit')


def seed(schema):
    issuer = Session(500, dict(id='source', initial=source()), schema)
    issuer.db.executescript(ISSUE)
    issuer.db.close()
    with closing(sqlite3.connect(':memory:')) as db:
        db.executescript(draft.SCHEMA + SCHEMA)
        db.execute('ATTACH DATABASE ? AS src', (str(issuer.path),))
        seen = draft.preview(db)
        require(seen.text == PARA and draft.adopt(db, seen) == 'saved', 'paragraph')
        db.execute('DETACH DATABASE src')
        require(draft.look_back(db) is None, 'source still connected')
        require(draft.offline(db, 'write', 1, PARA.index('西'), '东') == 'saved', 'rewrite')
        return db.serialize()


def test(root, initial, purpose, body, answer):
    require(body == MINE, 'W0-01 expected revision two')
    denied = ['export-only', 'other-reviewer', 'different-purpose', 'moved', 'superseded', 'changed-before']
    admitted = ['not-sent', 'gap', 'empty', 'revoked', 'late', 'back', 'read-then-edit',
                'read-then-revoke', 'leave', 'abort', 'adopt']
    for name in denied + admitted:
        path = root / (name + '.sqlite')
        with path.open('xb') as stream:
            stream.write(initial)
        grant = (2, 'a', 'local-x', purpose, 1)
        with open_work(path) as db, db:
            if name == 'export-only':
                db.execute('UPDATE work SET exportable=1')
            else:
                db.execute('INSERT INTO permit VALUES(1,?,?,?,?,?,1)', grant)
                if name == 'other-reviewer':
                    db.execute("UPDATE permit SET reviewer='b'")
                if name == 'different-purpose':
                    db.execute("UPDATE permit SET purpose='译文'")
                if name == 'moved':
                    db.execute("UPDATE permit SET destination='other'")
                if name == 'superseded':
                    db.execute('UPDATE permit SET generation=2')
        preview = grant + (body,)
        if name == 'changed-before':
            edit(path, 2, '南')
        packet = dispatch(path, preview)
        attempts = []

        def stand_in(value):
            require(value == ('a', 'local-x', purpose, body), 'minimal packet')
            attempts.append(value)
            return ' ' if name == 'empty' else answer

        if name in denied:
            require(packet is None and inspect(path)[0] == 'none', name)
            print('proposal', name, 'no packet')
            continue
        require(packet and inspect(path) == ('unknown', 2, body, 0, 2, None, None), 'reservation is not a result')
        result = None if name == 'not-sent' else stand_in(packet)
        require(dispatch(path, preview) is None, 'no second packet')
        require(not receive(path, 2, answer), 'unrelated callback')
        if name in ('late', 'back'):
            edit(path, 2, '南')
            if name == 'back':
                edit(path, 3, '东')
        if name == 'revoked':
            with open_work(path) as db, db:
                db.execute('UPDATE permit SET enabled=0')
            require(not receive(path, 1, result), name)
        elif name == 'empty':
            require(receive(path, 1, result) and not receive(path, 1, '另一次'), name)
        elif name not in ('not-sent', 'gap'):
            require(receive(path, 1, result) and not receive(path, 1, '另一次'), name)
        seen = inspect(path)
        require(inspect(path) == seen and seen[3:5] == (0, 2) and seen[-1] is None, 'read changed work')
        if name in ('not-sent', 'gap', 'empty', 'revoked'):
            status = {'empty': 'empty', 'revoked': 'unavailable'}.get(name, 'unknown')
            require(seen == (status, 2, body, 0, 2, None, None), name)
        elif name in ('late', 'back'):
            expected_body = body.replace('东', '南') if name == 'late' else body
            require(seen == ('older', 3 if name == 'late' else 4, expected_body, 0, 2, answer, None), name)
        else:
            require(seen == ('unapplied', 2, body, 0, 2, answer, None), name)
        if name == 'read-then-edit':
            edit(path, 2, '南')
        if name == 'read-then-revoke':
            with open_work(path) as db, db:
                db.execute('UPDATE permit SET generation=2')
        if name == 'abort':
            try:
                append_by_person(path, seen, abort=True)
                raise AssertionError('missing fault')
            except sqlite3.IntegrityError as exc:
                require(str(exc) == 'stamp fault', name)
        elif name != 'leave':
            require(append_by_person(path, seen) == (name == 'adopt'), name)
        if name == 'adopt':
            require(not append_by_person(path, seen), 'double tap')
        final = inspect(path)
        expected = (('adopted', 3, body + '\n' + answer, 0, 2, answer, 3) if name == 'adopt' else
                    ('unavailable', 2, body, 0, 2, None, None) if name == 'read-then-revoke' else
                    ('older', 3, body.replace('东', '南'), 0, 2, answer, None) if name == 'read-then-edit' else seen)
        require(final == expected and never_export(path, final[1]), name)
        require(len(attempts) == int(name != 'not-sent'), 'no replay on read')
        print('proposal', name, 'attempts', len(attempts), final[0], 'target', final[4], 'current', final[1])


def never_export(path, revision):
    with open_work(path) as db:
        return draft.offline(db, 'offer', revision, target='first') == 'blocked'
