"""In the disposable checkout only. Inspect committed data on another SQLite connection."""
from contextlib import closing
import json
from pathlib import Path
import sys

sys.path.insert(0, str(Path.cwd()))
import store


class First(store.Session):
    def __init__(self, number, case, schema):
        super().__init__(number, case, schema)
        self.row.update(frames=[], calls=[], readiness=[])
        self.stage = 'new'
        self.reads = 0
        self.commits = 0
        table = {'branch-fault': 'branches', 'write-fault': 'branch_messages'}.get(case['id'])
        if table:
            self.db.execute(f"""CREATE TEMP TRIGGER fail_write BEFORE INSERT ON `{table}`
                             BEGIN SELECT RAISE(ABORT, 'fixture fault'); END""")

    def durable(self):
        with closing(store.connect(self.path)) as reader:
            reader.execute('PRAGMA query_only=ON')
            return store.snapshot(reader, self.tables)

    def handle(self, op, *args):
        if op == 'frame':
            store.require(not self.stack)
            self.stage = args[0]
            self.row['frames'].append(dict(stage=self.stage, view=args[1], db=self.durable(),
                                           reads=self.reads, commits=self.commits, calls=len(self.row['calls'])))
            return {}
        if op == 'receive':
            host, body = args
            store.require(host in ('a.invalid', 'b.invalid'))
            self.row['calls'].append(dict(host=host, body=body, seen=self.durable()))
            if body.get('stream'):
                chunk = json.dumps(dict(choices=[dict(delta=dict(content='查过了。'))]))
                return {'text': f'data: {chunk}\n\ndata: [DONE]\n\n'}
            return {'text': json.dumps(dict(choices=[dict(message=dict(content='演出时间'))]))}
        if op == 'reconnect':
            store.require(not self.stack)
            self.db.close()
            self.db = store.connect(self.path)
            return {}
        if op == 'select' and 'SELECT * FROM model_configs ORDER BY createdAt' in args[0]:
            self.reads += 1
        result = super().handle(op, *args)
        if op == 'end' and not self.stack:
            self.commits += int(not self.failed)
            db = self.durable()
            self.row['readiness'].append([len(db.get('conversations', [])), len(db.get('branches', [])),
                                          len(db.get('branch_messages', [])), not self.failed])
        return result


store.Session = First
store.main()
