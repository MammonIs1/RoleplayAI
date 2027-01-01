"""Design experiment only. One explicitly granted plain BMP paragraph, one local draft."""

from contextlib import closing
from dataclasses import dataclass
import json
from pathlib import Path
import sqlite3
import sys


SCHEMA = """
CREATE TABLE work (
    id INTEGER PRIMARY KEY CHECK(id=1), revision INTEGER NOT NULL,
    text TEXT NOT NULL, cursor INTEGER NOT NULL, kind TEXT NOT NULL,
    exportable INTEGER NOT NULL CHECK(exportable IN (0,1))
);
CREATE TABLE link (
    draft INTEGER PRIMARY KEY REFERENCES work(id), ticket TEXT NOT NULL, edition INTEGER NOT NULL
);
"""


@dataclass(frozen=True)
class Preview:
    ticket: str
    edition: int
    decision: int
    version: str
    text: str
    link: bool


def preview(db):
    # The synthetic issuer supplies one already mapped occurrence, not arbitrary Markdown.
    row = db.execute('''SELECT g.ticket, g.edition, g.decision, v.id, v.content, g.para, g.linkable
        FROM src.grant_one g JOIN src.conversations c ON c.id=g.conv
        JOIN src.branches b ON b.conversationId=c.id AND b.id=g.branch AND c.activeBranchId=b.id
        JOIN src.branch_messages r ON r.branchId=b.id AND r.messageId=g.msg AND r.deleted=0
        JOIN src.messages m ON m.id=r.messageId AND m.conversationId=c.id
        JOIN src.message_versions v ON v.messageId=m.id AND r.versionId=v.id AND v.id=g.ver
        WHERE g.sealed=1 AND g.readable=1 AND g.keep_local=1 AND v.contentType='text' ''').fetchone()
    if not row:
        return None
    ticket, edition, decision, version, body, n, link = row
    parts = body.split('\n\n')
    if not 1 <= n <= len(parts) or not parts[n - 1].strip():
        return None
    return Preview(ticket, edition, decision, version, parts[n - 1], bool(link))


def adopt(db, seen, before_write=None):
    # ATTACH and BEGIN IMMEDIATE serialize this local issuer with acceptance.
    # A grant to keep a separate copy is not a grant to export it.
    with db:
        db.execute('BEGIN IMMEDIATE')
        if seen is None or preview(db) != seen:
            return 'review'
        if before_write:
            before_write()
        db.execute("INSERT INTO work VALUES(1,1,?,0,'copy',0)", (seen.text,))
        if seen.link:
            db.execute('INSERT INTO link VALUES(1,?,?)', (seen.ticket, seen.edition))
    return 'saved'


def look_back(db):
    # Explicit lookup of the old occurrence only. Does not follow the active pin.
    ref = db.execute('SELECT ticket, edition FROM link WHERE draft=1').fetchone()
    if not ref or 'src' not in {r[1] for r in db.execute('PRAGMA database_list')}:
        return None
    row = db.execute('''SELECT v.content, g.para FROM src.grant_one g
        JOIN src.messages m ON m.conversationId=g.conv AND m.id=g.msg
        JOIN src.message_versions v ON v.messageId=m.id AND v.id=g.ver
        JOIN src.branch_messages r ON r.messageId=m.id AND r.branchId=g.branch AND r.deleted=0
        WHERE g.ticket=? AND g.edition=? AND g.sealed=1 AND g.readable=1 AND g.linkable=1''', ref).fetchone()
    return row[0].split('\n\n')[row[1] - 1] if row else None


def offline(db, op, revision=None, offset=None, char=None, target=None):
    if op == 'source':
        return look_back(db)
    if op == 'read':
        return db.execute('SELECT revision,text,cursor,kind FROM work WHERE id=1').fetchone()
    if op == 'write':
        # The test paragraph contains only single-unit CJK characters/punctuation.
        if len(char) != 1 or not '\u4e00' <= char <= '\u9fff':
            raise ValueError('outside the one-character trial')
        with db:
            result = db.execute('''UPDATE work SET text=substr(text,1,?) || ? || substr(text,?),
                revision=revision+1, cursor=?, kind='rewrite', exportable=0
                WHERE id=1 AND revision=? AND ? >= 0 AND ? < length(text)''',
                                (offset, char, offset + 2, offset + 1, revision, offset, offset))
        return 'saved' if result.rowcount == 1 else 'stale'
    if target not in ('first', 'second', 'third') or op not in ('offer', 'readback'):
        raise ValueError('unknown local destination or operation')
    dest = Path(target + '.txt')
    with db:
        db.execute('BEGIN IMMEDIATE')
        row = db.execute('SELECT text FROM work WHERE id=1 AND revision=? AND exportable=1', (revision,)).fetchone()
        if row is None:
            return 'blocked'
        data = row[0].encode('utf-8')
        try:
            if op == 'offer':
                with dest.open('xb') as out:
                    if out.write(data) != len(data):
                        return 'short'
                return 'unverified'
            with dest.open('rb') as stream:
                return 'equal' if stream.read(len(data) + 1) == data else 'different'
        except OSError:
            return 'unavailable'


if __name__ == '__main__':
    def no_socket(event, args):
        if event.startswith('socket.'):
            raise RuntimeError('not an offline operation')

    sys.addaudithook(no_socket)
    with closing(sqlite3.connect('file:work.sqlite?mode=rw', uri=True)) as local:
        print(json.dumps(offline(local, **json.load(sys.stdin)), ensure_ascii=False))
