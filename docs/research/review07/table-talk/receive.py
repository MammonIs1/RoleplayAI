# Appended to the archived first-question driver. All I/O here is local.
class Table(First):
    def __init__(self, number, case, schema):
        super().__init__(number, case, schema)
        self.row.update(plans=[], history=[])
        self.picks = iter(case['pick'])

    def handle(self, op, *args):
        if op == 'preset':
            store.require(not self.stack and self.case['suffix'])
            store.require(self.db.execute("UPDATE conversations SET promptPresetId='edge'").rowcount == 1)
            return {}
        if op == 'plan':
            self.row['plans'].append(args[0])
            return {}
        if op == 'visible':
            self.row['history'].append(args)
            return {}
        if op != 'receive':
            return super().handle(op, *args)
        host, body, speaking = args
        store.require(not self.stack and host in [s + '.invalid' for s in 'dnslxy'] and not body.get('stream'))
        calls = self.row['calls']
        n = len(calls) + 1
        status = 400 if self.case['fail'] == n else 200
        if status == 400:
            answer = '未受理'
        elif self.case['blank'] == n:
            answer = ''
        elif body['messages'][0]['content'].startswith('你是导演'):
            answer = next(self.picks)
        elif self.case['same']:
            answer = '潮水还没退。'
        else:
            answer = dict(n='我在北渡等。', s='明早开船。', l='我留盏灯。', x='我来带路。', y='先去码头。')[host[0]]
        calls.append(dict(host=host, body=body, speaking=speaking, status=status, answer=answer, seen=self.durable()))
        data = dict(choices=[dict(message=dict(content=answer))]) if status == 200 else dict(error=dict(message=answer))
        return dict(status=status, text=json.dumps(data))


store.Session = Table
store.main()
