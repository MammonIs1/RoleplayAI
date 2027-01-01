# Appended to the private First driver only. Do not edit the shared driver's SQL or transaction logic.


class Middle(First):
    def __init__(self, number, case, schema):
        super().__init__(number, case, schema)
        self.row['units'] = []
        self.pending = None
        self.injected = False

    def handle(self, op, *args):
        if op == 'receive':
            host, body = args
            store.require(not self.stack and host in ('a.invalid', 'b.invalid') and body['stream'])
            n = len(self.row['calls']) + 1
            self.row['calls'].append(dict(host=host, body=body, seen=self.durable()))
            mode = self.case.get('answer') if n == 1 else None
            if mode == 'empty':
                return {'text': 'data: [DONE]\n\n'}
            first_reply = self.case['id'] not in ('keep', 'discard', 'discard-cancel', 'discard-repair')
            answer = ['西灯'] if mode == 'cut' else ['西灯', '亮时上船。'] if n == 1 and first_reply else [f'回信{n}。']
            chunks = [dict(choices=[dict(delta=dict(content=s))]) for s in answer]
            stream = ''.join('data: ' + json.dumps(d) + '\n\n' for d in chunks)
            if mode == 'cut':
                return {'text': stream, 'cut': True}
            return {'text': stream + 'data: [DONE]\n\n'}

        if op == 'begin' and not self.stack and self.row['calls']:
            store.require(self.pending is None)
            self.pending = dict(start=len(self.trace), call=len(self.row['calls']), fault=None)
        if op == 'insert' and self.pending and not self.injected:
            fault = self.case.get('fault')
            table = {'version': 'message_versions', 'pin': 'branch_messages', 'ack': 'branch_messages'}.get(fault)
            if table and f'INTO `{table}` ' in args[0]:
                store.require(len(self.stack) == 1 and len(self.row['calls']) == 1)
                self.pending['fault'] = fault
                self.injected = True
                if fault != 'ack':
                    self.db.execute(f"""CREATE TEMP TRIGGER refuse_once BEFORE INSERT ON `{table}`
                                    BEGIN SELECT RAISE(ABORT, 'fixture refusal'); END""")
        if op == 'update' and args[0].startswith('DELETE FROM '):
            # Only the two generated statements of BranchUseCase.delete. Existing UPDATE path unchanged.
            sql, values = args
            store.require(self.stack and not self.stack[-1] and sql in ('DELETE FROM branches WHERE id = ?',
                          'DELETE FROM branch_messages WHERE branchId = ?') and len(values) == 1)
            event = ['delete', sql.split()[2], values, sql, None]
            self.trace.append(event)
            try:
                event[-1] = self.db.execute(sql, values).rowcount
                return {'changed': event[-1]}
            except store.sqlite3.IntegrityError as exc:
                event[-1] = str(exc)
                return {'abort': str(exc)}
        result = super().handle(op, *args)
        if op == 'frame' and args[0] == 'ready':
            self.row['before'] = [list(x) for x in self.db.execute(
                'SELECT rowid,position FROM branch_messages WHERE branchId=? ORDER BY position', (args[1]['west'],))]
        if op == 'update' and 'abort' in result:
            result['io'] = self.case.get('io', False)
        if op == 'frame':
            self.row['frames'][-1]['units'] = len(self.row['units'])
        if op == 'end' and not self.stack and self.pending:
            unit, self.pending = self.pending, None
            unit.update(stop=len(self.trace), failed=self.failed, db=self.durable())
            self.row['units'].append(unit)
            if unit['fault'] == 'ack':
                store.require(not self.failed)
                return {'abort': 'fixture lost acknowledgement'}
        return result


store.Session = Middle
store.main()
