# Only appended to a temporary copy of the First driver. The two possible calls are independent.
class Voice(First):
    def handle(self, op, *args):
        if op == 'removeCard':
            store.require(not self.stack and self.case['change'] == 'missing')
            with closing(store.connect(self.path)) as other:
                store.require(other.execute('DELETE FROM characters WHERE id=?', ('C',)).rowcount == 1)
            return {}
        if op == 'receive':
            host, body = args
            store.require(host in ('a.invalid', 'b.invalid'))
            self.row['calls'].append(dict(host=host, body=body, seen=self.durable()))
            if not body.get('stream'):
                store.require(body['max_tokens'] == 700 and self.case['extract'])
                answer = dict(memories=[dict(subject='客人', predicate='询问', content='客人问过下一班船。')])
                return {'text': json.dumps(dict(choices=[dict(message=dict(content=json.dumps(answer)))]))}

            def chunk(text):
                return 'data: ' + json.dumps(dict(choices=[dict(delta=dict(content=text))])) + '\n\n'

            return dict(first=chunk('天亮'), last=chunk('再走。') + 'data: [DONE]\n\n',
                        held=self.case['hold'], cut=self.case['answer'] == 'cut')
        return super().handle(op, *args)


store.Session = Voice
store.main()
