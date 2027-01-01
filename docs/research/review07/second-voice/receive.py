# Appended to the table-talk driver in the temporary checkout.
class Second(Table):
    def handle(self, op, *args):
        if op != 'receive' or not args[1].get('stream'):
            return super().handle(op, *args)
        host, body, speaking = args
        store.require(not self.stack and not speaking and host in ['d.invalid', 'l.invalid', 'x.invalid'])
        result = self.case['result']
        status = 400 if result == 'reject' else 200
        actions = [s for s in self.case['steps'] if s in ('redo', 'more', 'during')]
        step = actions[sum(bool(v['body'].get('stream')) for v in self.row['calls'])]
        a, b = ('改去', '东岸。') if step == 'redo' else ('就在', '那座钟下。')
        self.row['calls'].append(dict(host=host, body=body, speaking=speaking, status=status, seen=self.durable()))
        if status != 200:
            return dict(status=status, text=json.dumps(dict(error=dict(message='本机拒绝'))))

        def chunk(s):
            return 'data: ' + json.dumps(dict(choices=[dict(delta=dict(content=s))])) + '\n\n'
        return dict(status=status, first=chunk(a), last=chunk(b) + 'data: [DONE]\n\n', cut=result == 'cut')


store.Session = Second
store.main()
