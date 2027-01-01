"""Driver for the JVM observer, in its temporary git archive only."""

import json
from contextlib import closing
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
        elif op == 'update':
            sql, values = args
            require(self.stack and not self.stack[-1])
            match = re.match(r'UPDATE (?:OR \w+ )?`?(\w+)`? SET ', sql)
            require(match and match[1] in self.tables)
            event = [op, match[1], values, sql, 'ok']
            self.trace.append(event)
            try:
                changed = self.db.execute(sql, values).rowcount
                event[-1] = changed
                return {'changed': changed}
            except sqlite3.IntegrityError as exc:
                event[-1] = str(exc)
                return {'abort': str(exc)}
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


class EditSession(Session):
    """No extra transaction around the VM. Read durable states via another connection."""

    def prepare(self):
        require('base' not in self.row and not self.stack and not self.db.in_transaction)
        with closing(connect(self.path)) as other:
            for sql, params in self.case['competing']:
                require(other.execute(sql, params).rowcount == 1)
            self.row['base'] = snapshot(other, self.tables)
        if self.case['fault']:
            verb, table = self.case['fault']
            require(verb in ('INSERT', 'UPDATE') and table in self.tables)
            self.db.execute(f"""CREATE TEMP TRIGGER fail_save BEFORE {verb} ON `{table}`
                            BEGIN SELECT RAISE(ABORT, 'save fault'); END""")
        self.trace.append(['ready'])

    def handle(self, op, *args):
        if op == 'arm':
            require('attempts' not in self.row)
            self.row.update(attempts=[], visible=[])
            self.trace.append([op])
            if not self.case['late']:
                self.prepare()
            return {}
        if op == 'attempt':
            require('base' in self.row and not self.stack)
            key = 'result' if 'auto' in self.case else 'refresh'
            self.row['attempts'].append({'error': args[0], key: args[1], 'after': snapshot(self.db, self.tables)})
            self.trace.append([op])
            if self.case['retry'] and len(self.row['attempts']) == 1:
                # Reconnect to remove the connection-local fault, preserving committed data.
                self.db.close()
                self.db = connect(self.path)
            return {}
        if op == 'begin' and 'base' not in self.row:
            # Only valid for a VM which already read the target outside a transaction.
            require(self.case['late'] and self.trace[-1][0] == 'select' and
                    any(event[0] == 'arm' for event in self.trace))
            self.prepare()
        result = super().handle(op, *args)
        if op == 'end' and not self.stack:
            with closing(connect(self.path)) as reader:
                reader.execute('PRAGMA query_only = ON')
                self.row['visible'].append(snapshot(reader, self.tables))
        return result


class AutoSession(EditSession):
    def __init__(self, number, c, schema):
        super().__init__(number, c, schema)
        if c['reverse']:
            self.db.execute('PRAGMA reverse_unordered_selects = ON')
            require(self.db.execute('PRAGMA reverse_unordered_selects').fetchone()[0] == 1)

    def handle(self, op, *args):
        if op == 'receive':
            require(not self.stack and 'attempts' in self.row and 'receiver' not in self.row)
            self.row['receiver'] = args[0]
            self.trace.append([op])
            if self.case['during']:
                with closing(connect(self.path)) as other:
                    for sql, params in self.case['during']:
                        require(other.execute(sql, params).rowcount == 1)
                    self.row['changed'] = snapshot(other, self.tables)
                self.trace.append(['during'])
            return {}
        result = super().handle(op, *args)
        if op == 'select' and 'final' not in self.row:
            require('id' in result['columns'])
            index = result['columns'].index('id')
            self.trace[-1].append([r[index] for r in result['rows']])
        return result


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
            driver = AutoSession if 'auto' in case else EditSession if 'action' in case else Session
            session = driver(len(events), case, schema)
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
