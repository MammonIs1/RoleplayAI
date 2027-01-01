"""Private driver inside the disposable archive. No product files written."""
from contextlib import closing
from pathlib import Path
import sqlite3
import sys

sys.path.insert(0, str(Path.cwd()))
import store


class Reading(store.Session):
    def __init__(self, number, case, schema):
        super().__init__(number, case, schema)
        self.db.execute('PRAGMA query_only=ON')
        self.row.update(search=[], change=0, pageFaults=0)

    def handle(self, op, *args):
        store.require(op in ('select', 'change', 'reopen', 'finish'))
        if op == 'change':
            # A different actor commits while an already-read answer is held back.
            store.require(not self.row['change'] and len(self.row['search']) == 1)
            with closing(store.connect(self.path)) as writer:
                sql, params = self.case['change']
                self.row['change'] = writer.execute(sql, params).rowcount
                store.require(self.row['change'] == 1)
                self.row['external'] = store.snapshot(writer, self.tables)
            return {}
        if op == 'select':
            sql, values = args
            if 'mv.content LIKE' in sql:
                # One controlled difference at the driver, never a fallback on error.
                event = dict(original=sql, bound=values)
                self.row['search'].append(event)
                if self.case['lane'] == 'contrast':
                    bad, single = r"ESCAPE '\\'", r"ESCAPE '\'"
                    store.require(sql.count(bad) == 1)
                    sql = sql.replace(bad, single)
                event['executed'] = sql
                try:
                    result = super().handle(op, sql, values)
                except sqlite3.OperationalError as e:
                    store.require(str(e) == 'ESCAPE expression must be a single character')
                    event['error'] = str(e)
                    return {'abort': str(e)}
                event['positions'] = [r[result['columns'].index('position')] for r in result['rows']]
                return result
            if self.case['maneuver'] == 'page-error' and 'AS versionCount' in sql and 'bm.position >' not in sql:
                self.row['pageFaults'] += 1
                return {'abort': 'isolated page fault'}
        if op == 'reopen':
            store.require(self.db.total_changes == sum(map(len, self.case['initial'].values())))
        return super().handle(op, *args)


store.Session = Reading
store.main()
