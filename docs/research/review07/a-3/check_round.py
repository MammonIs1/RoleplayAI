"""A-3: private JVM round(s) and host SQLite in a new archive of a trusted, reviewed HEAD."""

import argparse
from contextlib import chdir, closing
import json
from pathlib import Path
import select
import signal
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
DB = HERE.parent / 'w0-09'
sys.path[:0] = [str(DB), str(HERE.parent / 'w0-03'), str(HERE.parent / 'w0-01')]
from check import capture_fixture
from oracle import graph, require
from scope import workspace
from store import Session, connect, snapshot
import review


def render(root):
    chat = (root / 'app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt').read_text()
    shared = (DB / 'probe.kt').read_text()

    def part(src, start, end):
        require(src.count(start) == src.count(end) == 1 and src.index(start) < src.index(end), start)
        return src[src.index(start):src.index(end)]

    methods = part(chat, '    private suspend fun runSingleAgentRound(', '    companion object {\n        internal fun levelLabel')
    for old, new in [('            generateAgentReply(', '            wire.call("prepared")\n            generateAgentReply('),
                     ('val id = try {', 'wire.call("final", output.content)\n                val id = try {'),
                     ('target.append(container.insertDelete, output)',
                      'target.append(container.insertDelete, output).also { wire.call("staged", it) }'),
                     ('recordStats(id, output, null)', 'wire.call("saved", id); recordStats(id, output, null)')]:
        require(methods.count(old) == 1, old)
        methods = methods.replace(old, new)
    imports = part(shared, 'import ai.roleplay.data.db.dao.*', 'private val root =')
    bridge = part(shared, 'private class Statement(', '// Restore scenario follows.')
    names = 'stats prompt character agent provider world memory relationship knowledge tool agentRun registry'.split()
    methods_db = ''.join(f'    override fun {n}Dao() = {n[0].upper() + n[1:]}Dao_Impl(this)\n' for n in names)
    bridge = bridge.replace(': RoomDatabase() {', ': AppDatabase() {').replace(
        '    fun messageDao():', methods_db + '    override fun messageDao():')
    code = (HERE / 'round.kt').read_text()
    for k, v in [('imports', imports), ('bridge', bridge), ('methods', methods),
                 ('root', json.dumps(str(root)).replace('$', r'\$'))]:
        anchor = '@@' + k + '@@'
        require(code.count(anchor) == 1, anchor)
        code = code.replace(anchor, v)
    require('@@' not in code and '.proceed(' not in code and 'router.newProvider(' not in code, 'transport')
    return code


PURPOSE = '只核这段通知能否推出开场时间，不查外部资料。'
BODY = '北厅今晚八点入场，东门验票。'
ANSWER = '八点是入场时间，未写开场时间。'


def cases(initial):
    for tools in (False, True):
        cuts = ['prepared', 'final', 'staged', 'saved', 'normal', 'fault', 'blank', 'single', 'same', 'late']
        for cut in cuts + (['step'] if tools else []):
            name = ('declared' if tools else 'plain') + '-' + cut
            g = graph('c')
            del g['characters'], g['character_fields']
            w = workspace('bound', False, False, '', False, False)
            for k in ('providers', 'model_configs', 'agents'):
                g[k] = w[k][:1]
            g['model_configs'][0]['fallbackConfigId'] = None
            g['agents'][0].update(prompt='只根据用户给的字判断。', toolIdsJson='["web_search"]' if tools else '[]')
            g['conversations'][0].update(mode='CHAT', settingsJson='{"agentId":"a"}', characterIdsJson='[]',
                                        modelConfigId='x', title='核对')
            g['messages'][0].update(speakerId=None, speakerType='USER')
            path = None
            question = PURPOSE + '\n' + BODY if cut == 'same' else '八点入场，能推出开场时间吗？'
            if cut not in ('single', 'same'):
                # A paste into a synthetic empty chat. No production code has this independent DB.
                path = Path(name + '.sqlite').resolve()
                with path.open('xb') as out:
                    out.write(initial)
                require(review.inspect(path) == ('none', 2, BODY, 0, None, None, None), name)
                question = PURPOSE + '\n' + review.inspect(path)[2]
            g['message_versions'][0].update(content=question, source='USER_INPUT')
            yield dict(id=name, tools=tools, cut=cut, path=path, initial=g,
                       question=question, answer='' if cut == 'blank' else ANSWER)


class Trial(Session):
    def __init__(self, number, c, schema):
        super().__init__(number, c, schema)
        self.db.close()
        self.hits = []
        self.marks = []
        self.views = []
        self.ended = None
        self.interrupt = False

    def durable(self):
        with closing(connect(self.path)) as other:
            other.execute('PRAGMA query_only = ON')
            return snapshot(other, self.tables)

    def call(self, phase, op, *args):
        if op == 'openCase':
            self.db = connect(self.path)
            if phase == 'read':
                self.db.execute('PRAGMA query_only = ON')
            elif phase == 'send' and self.case['cut'] == 'fault':
                self.db.execute("""CREATE TEMP TRIGGER fail_save BEFORE INSERT ON branch_messages
                    BEGIN SELECT RAISE(ABORT, 'local fault'); END""")
            return {}
        if op == 'closed':
            require(not self.stack and not self.db.in_transaction, 'open transaction')
            self.db.close()
            return {}
        if phase == 'read':
            require(op in ('select', 'seen'), 'read-only')
        if op == 'seen':
            require(phase == 'read', op)
            self.views.append(args[0])
            return {}
        if op == 'receive':
            require(phase == 'send' and not self.stack and not self.hits, 'attempt')
            self.hits.append(args[0])
            self.at_call = self.durable()
            if self.case['cut'] == 'late':
                review.edit(self.case['path'], 2, '南')
            reply = dict(content=self.case['answer'])
            if args[0].get('stream'):
                frame = json.dumps(dict(choices=[dict(delta=reply)]))
                return {'text': f'data: {frame}\n\ndata: [DONE]\n\n'}
            return {'text': json.dumps(dict(choices=[dict(message=reply)]))}
        if op in ('prepared', 'final', 'staged', 'saved', 'endRound'):
            require(phase == 'send' and bool(self.stack) == (op == 'staged'), op)
            if op == 'prepared':
                self.prepared = self.durable()
            if op == 'final':
                require(args == (ANSWER,), 'nonblank terminal answer')
            if op == 'staged':
                require(self.db.execute('SELECT count(*) FROM branch_messages').fetchone()[0] == 2, 'inner pin')
                require(len(self.durable()['branch_messages']) == 1, 'uncommitted pin')
            if op == 'saved':
                require(len(self.durable()['branch_messages']) == 2, 'committed pin')
            if op == 'endRound':
                self.ended = args
            self.marks.append(op)
            self.interrupt = op == self.case['cut']
            return {}
        if op == 'update':
            # KSP uses multi-line SQL for run/step transitions. Execute the original verbatim.
            sql, params = args
            require(self.stack and not self.stack[-1] and sql.lstrip().startswith('UPDATE '), op)
            return {'changed': self.db.execute(sql, params).rowcount}
        result = super().handle(op, *args)
        if phase == 'send' and self.case['cut'] == 'step' and op == 'end' and not self.stack:
            snap = self.durable()
            if snap.get('run_steps') and snap['run_steps'][0]['status'] == 'success':
                require(snap['agent_runs'][0]['status'] == 'running', 'terminal step gap')
                self.interrupt = True
                self.marks.append('step')
        return result


def execute(launch, phase, jobs):
    cmd = [launch['java'], '-cp', launch['cp'], 'ai.roleplay.ui.chat.RoundProcess', phase, *jobs]
    with subprocess.Popen(cmd, text=True, stdin=subprocess.PIPE, stdout=subprocess.PIPE) as child:
        active = None
        remaining = list(jobs)
        try:
            while True:
                require(select.select([child.stdout], [], [], 45)[0], f'timeout in {phase}')
                line = child.stdout.readline()
                if not line:
                    break
                op, *args = json.loads(line)
                if op == 'openCase':
                    require(not active and args == [remaining.pop(0)], 'case order')
                    active = jobs[args[0]]
                result = active.call(phase, op, *args)
                if active.interrupt:
                    # Only this locally spawned, pipe-blocked worker. Not Gradle or a device process.
                    require(phase == 'send' and len(jobs) == 1, 'unexpected interruption')
                    child.kill()
                    require(child.wait(timeout=10) == -signal.SIGKILL, 'worker did not stop at cut')
                    active.db.close()  # host connection rolls back any unfinished outer transaction
                    active.stack.clear()
                    active.interrupt = False
                    return
                print(json.dumps(result), file=child.stdin, flush=True)
                if op == 'closed':
                    active = None
            require(child.wait(timeout=10) == 0 and not active and not remaining, f'incomplete {phase}')
        finally:
            if child.poll() is None:
                child.kill()
                child.wait(timeout=10)


def run(launch, schema, initial):
    jobs = {c['id']: Trial(i, c, schema) for i, c in enumerate(cases(initial))}
    for name, job in jobs.items():
        execute(launch, 'send', {name: job})
        job.pre = job.durable()
    execute(launch, 'startup', jobs)
    for job in jobs.values():
        job.post = job.durable()
    for _ in range(2):
        execute(launch, 'read', jobs)
        for job in jobs.values():
            require(job.post == job.durable(), 'inspection wrote data')
    return jobs


def assess(jobs, events):
    # A characterization, not a release test. Enforce instrumentation, privacy, atomicity and joins.
    summaries = {}
    for name, j in jobs.items():
        case, post = j.case, j.post
        cut, tools = case['cut'], case['tools']
        expected = ['prepared', 'final', 'staged', 'saved', 'endRound']
        if cut in expected:
            expected = expected[:expected.index(cut)+1]
        elif cut in ('step', 'blank', 'fault'):
            expected = dict(step=['prepared', 'step'], blank=['prepared', 'endRound'],
                            fault=['prepared', 'final', 'endRound'])[cut]
        require(j.marks == expected and len(j.hits) == int(cut != 'prepared'), (name, j.marks))
        require(len(j.views) == 2 and j.views[0] == j.views[1], 'fresh reads disagree')
        require(len(j.prepared.get('prompt_builds', [])) == 1 and not j.prepared.get('agent_runs'), name)
        if j.hits:
            body, = j.hits
            require(j.at_call.get('branch_messages') == j.prepared['branch_messages'], 'premature write')
            messages = [dict(role='system', content=case['initial']['agents'][0]['prompt']),
                        dict(role='user', content=case['question'])]
            require(body['messages'] == messages and body['model'] == 'fixture-x', 'unexpected material')
            declarations = [t['function']['name'] for t in body.get('tools', [])]
            require(declarations == (['web_search'] if tools else []) and bool(body.get('stream')) == tools, name)
        if cut == 'fault':
            require(j.ended[0] == 'not saved; retry disabled' and ['rollback'] in j.trace, 'fault not exercised')
        path = case['path']
        if path:
            changed = cut == 'late'
            text = BODY.replace('东', '南') if changed else BODY
            require(review.inspect(path) == ('none', 2 + int(changed), text, 0, None, None, None), 'draft changed')

        got = j.views[0]
        runs, steps = post.get('agent_runs', []), post.get('run_steps', [])
        require(len(runs) == len(got['records']) == len(steps) <= 1 and not post.get('tool_runs'), name)
        run_id = None
        run_summary = '-'
        if runs:
            run, step = runs[0], steps[0]
            run_id = run['id']
            require(run_id == step['runId'] and run['agentId'] == 'a' and run['conversationId'] == 'c', name)
            require(step['kind'] == 'model_call' and run['loopCount'] == 0, 'unexpected tool activity')
            record, = got['records']
            require(record[:3] == [run_id, run['status'], 0] and
                    record[5] == [[step['id'], step['kind'], step['status'], step['outputJson']]], name)
            redacted = [dict(role=m['role'], content=f"[redacted:{len(m['content'])}]") for m in messages]
            require(json.loads(step['inputJson']) == json.loads(run['inputJson']) == redacted, 'input privacy')
            before = j.pre['agent_runs'][0]['status']
            output = json.loads(step['outputJson'] or '{}')
            run_summary = (before, run['status'], step['status'], output, run['resultJson'] is not None,
                           record[3], record[4] is not None)
        pins = sorted(post['branch_messages'], key=lambda m: m['position'])
        require(len(pins) == len(post['messages']) == len(post['message_versions']) == len(got['messages']), name)
        projected = []
        for p, row in zip(pins, got['messages'], strict=True):
            m, = [m for m in post['messages'] if m['id'] == p['messageId']]
            v, = [v for v in post['message_versions'] if v['id'] == p['versionId'] and v['messageId'] == m['id']]
            require(p['branchId'] == 'c' and not p['deleted'] and
                    row[:4] == [m['id'], v['id'], m['speakerType'], v['content']], 'message join')
            if row[4]:
                require(row[4] == run_id and json.loads(v['metadataJson'])['runId'] == run_id, 'receipt')
            projected.append([row[2], row[3], bool(row[4])])
        require(projected[0] == ['USER', case['question'], False], name)
        has_answer = len(projected) == 2
        require(len(projected) <= 2 and has_answer == ('saved' in expected), 'answer durability')
        if has_answer:
            require(projected[1][:2] == ['AGENT', ANSWER], name)
        require(got['stats'] == [r['messageId'] for r in post.get('generation_stats', [])], 'stats join')
        if got['stats']:
            require(has_answer and got['stats'] == [got['messages'][1][0]], 'stats not anchored to answer')
        summary = (run_summary, projected, len(got['stats']), j.ended)
        summaries[name] = summary
        print(name, 'attempts', len(j.hits), 'run', run_summary, 'answer', int(has_answer), 'receipt',
              int(bool(projected[-1][-1])), 'stats', len(got['stats']), 'unchanged-since-prepared',
              j.prepared == post, 'ended', j.ended)
        if events:
            print(json.dumps(dict(marks=j.marks, hits=j.hits, read=summary), sort_keys=True, ensure_ascii=False))

    for lane in ['plain', 'declared']:
        names = [lane + '-' + key for key in ['normal', 'late', 'same']]
        print(lane, 'normal/late/identical-without-draft: same payload and read projection',
              all(jobs[k].hits == jobs[names[0]].hits and summaries[k] == summaries[names[0]] for k in names))
    print('current', len(jobs), 'attempts', sum(len(j.hits) for j in jobs.values()),
          'interrupted workers', sum(j.ended is None for j in jobs.values()), 'pure reads', len(jobs) * 2)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--events', action='store_true')
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix='a-3-') as tmp:
        root = Path(tmp)
        launch = capture_fixture(root, [], 'ai.roleplay.ui.chat.RoundTest', render)
        with chdir(root):
            schema = json.loads(Path('app/schemas/ai.roleplay.data.db.AppDatabase/14.json').read_text())['database']
            initial = review.seed(schema)
            jobs = run(launch, schema, initial)
            assess(jobs, args.events)
            review.test(root, initial, PURPOSE, BODY, jobs['plain-normal'].views[0]['messages'][-1][3])


if __name__ == '__main__':
    main()
