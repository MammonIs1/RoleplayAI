# Appended to the existing First driver *in the disposable checkout*.
class Meter(First):
    def __init__(self, number, case, schema):
        super().__init__(number, case, schema)
        self.row['writes'] = []
        self.pending = None

    def handle(self, op, *args):
        if op == 'receive':
            host, body = args
            store.require(not self.stack and host in ('a.invalid', 'b.invalid', 'moved.invalid') and body['stream'])
            n = len(self.row['calls']) + 1
            self.row['calls'].append(dict(host=host, body=body, seen=self.durable()))
            if n == 1 and self.case.get('empty'):
                return {'text': 'data: [DONE]\n\n'}
            answer = '请认蓝旗37。' if n == 1 or self.case.get('echo') else f'第{n}次答复。'
            chunk = dict(choices=[dict(delta=dict(content=answer))])
            if self.case.get('part'):
                chunk['usage'] = dict(prompt_tokens=17)
            elif self.case.get('output'):
                chunk['usage'] = dict(prompt_tokens=17, completion_tokens=6)
            elif not self.case.get('none'):
                p = 81 if self.case.get('alt') else 10 * n + 1
                chunk['usage'] = dict(prompt_tokens=p, completion_tokens=6 + n, total_tokens=p + 6 + n)
            return {'text': 'data: ' + json.dumps(chunk) + '\n\ndata: [DONE]\n\n'}

        if op == 'insert' and 'INTO `generation_stats` ' in args[0]:
            n = len(self.row['calls'])
            store.require(len(self.stack) == 1 and self.pending is None and n == len(self.row['writes']) + 1)
            if n in self.case['fault']:
                # The trigger rolls back with the refused insert transaction. No other table is targeted.
                self.db.execute("""CREATE TEMP TRIGGER refuse_stat BEFORE INSERT ON generation_stats
                                   BEGIN SELECT RAISE(ABORT, 'meter fault'); END""")
            self.pending = dict(before=self.durable(), n=n)
            self.row['writes'].append(self.pending)
        result = super().handle(op, *args)
        if op == 'end' and not self.stack and self.pending is not None:
            item, self.pending = self.pending, None
            lost = item['n'] == 1 and self.case.get('lost', False)
            item.update(after=self.durable(), rollback=self.failed, lost=lost)
            if lost:
                # Counterfactual control only: the driver reports failure *after* successful COMMIT.
                store.require(not self.failed)
                return {'abort': 'meter fault'}
        return result


store.Session = Meter
store.main()
