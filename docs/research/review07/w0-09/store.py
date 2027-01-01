"""Driver for the JVM observer, in its temporary git archive only."""

import json
from pathlib import Path
import re
import sqlite3
import sys


def require(condition):
    if not condition:
        raise ValueError('review fixture or transaction protocol')


def connect(path):
    db = sqlite3.connect(path, isolation_level=None)
    db.row_factory = sqlite3.Row
    db.execute('PRAGMA foreign_keys = ON')
    require(db.execute('PRAGMA foreign_keys').fetchone()[0] == 1)
    return db


def snapshot(db, tables):
    require(not db.in_transaction)
    require(not db.execute('PRAGMA foreign_key_check').fetchall())
    require(db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok')
    result = {}
    for table in tables:
        rows = [dict(r) for r in db.execute(f'SELECT * FROM `{table}`')]
        if rows:
            result[table] = sorted(rows, key=lambda r: json.dumps(r, sort_keys=True))
    return result


def seed(db, graph):
    db.execute('BEGIN')
    for table, rows in graph.items():
        for row in rows:
            fields = ','.join(f'`{k}`' for k in row)
            args = ','.join('?' for _ in row)
            db.execute(f'INSERT INTO `{table}` ({fields}) VALUES ({args})', list(row.values()))
    db.commit()


class Session:
    def __init__(self, number, c, schema):
        self.case = c
        self.path = Path(f'trial-{number}.sqlite')
        require(not self.path.exists())
        self.db = connect(self.path)
        self.tables = [item['tableName'] for item in schema['entities']]
        require(len(set(self.tables)) == 31)
        for item in schema['entities']:
            for obj in [item, *item.get('indices', [])]:
                self.db.execute(obj['createSql'].replace('${TABLE_NAME}', item['tableName']))
        seed(self.db, c['initial'])
        self.stack = []
        self.failed = False
        self.trace = []
        self.row = dict(id=c['id'], initial=snapshot(self.db, self.tables), trace=self.trace)

    def change(self):
        require('base' not in self.row)
        seed(self.db, self.case['extra'])
        for sql, params in self.case['edit']:
            require(self.db.execute(sql, params).rowcount == 1)
        self.row['base'] = snapshot(self.db, self.tables)
        if self.case['fault']:
            self.db.execute("""CREATE TEMP TRIGGER fail_field BEFORE INSERT ON character_fields
                            BEGIN SELECT RAISE(ABORT, 'field fault'); END""")
        self.trace.append(['local'])

    def handle(self, op, *args):
        if op == 'open':
            which = 'second' if 'preview' in self.row else 'first'
            source = self.case[which]
            self.trace.append([op, which, source['tag']])
            return source
        if op == 'close':
            self.trace.append([op, *args])
        elif op in ('preview', 'cancel', 'confirm', 'repeat'):
            require(not self.stack and op not in self.row)
            self.row[op] = args[0]
            self.trace.append([op])
            if op == 'preview':
                self.row['seen'] = snapshot(self.db, self.tables)
                if not self.case['late']:
                    self.change()
        elif op == 'begin':
            if not self.stack:
                if 'preview' in self.row and 'base' not in self.row:
                    self.change()
                self.db.execute('BEGIN IMMEDIATE')
                self.failed = False
            self.stack.append(False)
            self.trace.append([op, len(self.stack)])
        elif op == 'success':
            require(not self.stack[-1])
            self.stack[-1] = True
        elif op == 'end':
            if not self.stack.pop():
                self.failed = True
            if not self.stack:
                if self.failed:
                    self.db.rollback()
                else:
                    self.db.commit()
                self.trace.append(['rollback' if self.failed else 'commit'])
            else:
                self.trace.append(['end', len(self.stack) + 1])
        elif op == 'insert':
            sql, values = args
            require(self.stack and not self.stack[-1])
            match = re.fullmatch(r'INSERT (?:OR \w+ )?INTO `(\w+)` \(([^)]+)\) VALUES \([?,]+\)', sql)
            require(match and match[1] in self.tables)
            fields = [name.strip('`') for name in match[2].split(',')]
            bound = dict(zip(fields, values, strict=True))
            event = [op, match[1], bound, sql, 'ok']
            self.trace.append(event)
            try:
                return {'rowid': self.db.execute(sql, values).lastrowid}
            except sqlite3.IntegrityError as exc:
                event[-1] = str(exc)
                return {'abort': str(exc)}
        elif op == 'select':
            sql, values = args
            require(sql.lstrip().upper().startswith('SELECT '))
            if 'final' not in self.row:
                self.trace.append([op, sql, values])
            result = self.db.execute(sql, values)
            return {'columns': [col[0] for col in result.description], 'rows': [list(r) for r in result]}
        elif op == 'reopen':
            require(not self.stack and not self.db.in_transaction)
            self.db.close()
            self.db = connect(self.path)
            self.db.execute('PRAGMA query_only = ON')
            self.row['final'] = snapshot(self.db, self.tables)
        elif op == 'finish':
            require('final' in self.row)
            self.row['readback'] = args[0]
            self.db.close()
        else:
            raise ValueError(op)
        return {}


def main():
    cases = json.loads(Path('cases.json').read_text())
    schema = json.loads(Path('app/schemas/ai.roleplay.data.db.AppDatabase/14.json').read_text())['database']
    require(schema['version'] == 14)
    events, session = [], None
    for line in sys.stdin:
        op, *args = json.loads(line)
        result = {}
        if op == 'start':
            case = cases[len(events)]
            require(session is None and args == [case['id']])
            session = Session(len(events), case, schema)
        elif op == 'done':
            require(session is None and len(events) == len(cases))
            with Path('events.json').open('x') as out:
                json.dump(events, out)
            print('{}', flush=True)
            return
        else:
            result = session.handle(op, *args)
            if op == 'finish':
                events.append(session.row)
                session = None
        print(json.dumps(result), flush=True)
    raise RuntimeError('capture interrupted')


if __name__ == '__main__':
    main()
